import { configureApiClient } from '@bruzfin/api-client';
import {
  AccountService,
  AppLock,
  CatalogService,
  type ChartGateway,
  ConnectionMonitor,
  HouseholdService,
  type ImportFile,
  type ImportGateway,
  InMemorySessionStore,
  isoDate,
  SessionManager,
  type SessionStore,
  SignIn,
  type SummaryGateway,
  TransactionService,
} from '@bruzfin/core';
import { AppState } from 'react-native';
import { ApiAccountGateway } from '../infrastructure/api/ApiAccountGateway';
import { ApiCatalogGateway } from '../infrastructure/api/ApiCatalogGateway';
import { ApiChartGateway } from '../infrastructure/api/ApiChartGateway';
import { ApiCurrentUserGateway } from '../infrastructure/api/ApiCurrentUserGateway';
import { ApiHouseholdGateway } from '../infrastructure/api/ApiHouseholdGateway';
import { ApiImportGateway } from '../infrastructure/api/ApiImportGateway';
import { ApiSummaryGateway } from '../infrastructure/api/ApiSummaryGateway';
import { ApiTransactionGateway } from '../infrastructure/api/ApiTransactionGateway';
import { ExpoAuthSessionGateway } from '../infrastructure/auth/ExpoAuthSessionGateway';
import { AUTH_REDIRECT_URI, readAppConfig } from '../infrastructure/config/env';
import { pickStatementFile } from '../infrastructure/files/pickStatementFile';
import { statementUpload } from '../infrastructure/files/statementUpload';
import { clearOfflineDataOnSessionEnd } from '../infrastructure/offline/clearOnSessionEnd';
import { EncryptedResponseCache } from '../infrastructure/offline/EncryptedResponseCache';
import { expoCacheFilesDriver, expoCipherDriver } from '../infrastructure/offline/expoDrivers';
import { createOfflineFetch, startReconnectProbe } from '../infrastructure/offline/offlineFetch';
import { ExpoDeviceAuthenticator } from '../infrastructure/security/ExpoDeviceAuthenticator';
import {
  expoSecureStoreDriver,
  SECURE_KEYS,
  SecureAppLockSettings,
  SecurePendingRevocationQueue,
  SecureTokenStorage,
} from '../infrastructure/storage/secureStorage';

/** Parte do `AppLock` que a UI usa (estado observável e ações). */
export type AppLockPort = Pick<
  AppLock,
  'state' | 'subscribe' | 'enable' | 'disable' | 'unlock' | 'onBackground' | 'onForeground'
>;

/**
 * Dependências do app montadas no composition root.
 * Cada ticket que criar uma porta no @bruzfin/core adiciona aqui o caso de uso já ligado ao adapter.
 */
export type AppDependencies = {
  readonly sessionStore: SessionStore;
  readonly signIn: Pick<SignIn, 'execute'>;
  /** Sai da conta: apaga os tokens do aparelho e encerra a sessão no Keycloak (ou agenda, se offline). */
  readonly signOut: () => Promise<void>;
  readonly appLock: AppLockPort;
  /** Lar do usuário: ver, renomear, convidar e entrar com código. */
  readonly household: Pick<HouseholdService, 'load' | 'rename' | 'createInvite' | 'acceptInvite'>;
  /** Contas e cartões: listar, salvar (criar ou editar) e excluir. */
  readonly accounts: Pick<AccountService, 'list' | 'save' | 'remove'>;
  /** Cadastros do lar: categorias, estabelecimentos e tags. */
  readonly catalog: Pick<
    CatalogService,
    | 'categories'
    | 'saveCategory'
    | 'removeCategory'
    | 'merchants'
    | 'saveMerchant'
    | 'removeMerchant'
    | 'tags'
    | 'saveTag'
    | 'removeTag'
  >;
  /** Lançamentos: listar o mês, lançar, corrigir e excluir. */
  readonly transactions: Pick<TransactionService, 'list' | 'get' | 'save' | 'remove'>;
  /** Resumo do mês da tela Início (Lar · Só eu). */
  readonly summary: SummaryGateway;
  /** Gráficos do usuário e os números de cada um (aba Gráficos). */
  readonly charts: ChartGateway;
  /** Importação de extrato e fila "Para revisar" (nada entra sem confirmação). */
  readonly imports: ImportGateway;
  /** Seletor de arquivo do sistema (extrato); `null` se cancelar. */
  readonly pickFile: () => Promise<ImportFile | null>;
  /** Conexão com o servidor: "Sem conexão · atualizado em…" e formulários bloqueados quando offline. */
  readonly connection: Pick<ConnectionMonitor, 'state' | 'subscribe'>;
  /** Ao abrir o app: restaura a sessão do Keystore (renovando se venceu) e prepara o bloqueio. */
  readonly bootstrap: () => Promise<void>;
};

export const createAppDependencies = (): AppDependencies => {
  const config = readAppConfig();
  const sessionStore = new InMemorySessionStore();

  const authGateway = new ExpoAuthSessionGateway({
    issuer: config.authIssuer,
    clientId: config.authClientId,
    redirectUri: AUTH_REDIRECT_URI,
  });
  const sessionManager = new SessionManager(
    authGateway,
    new SecureTokenStorage(),
    sessionStore,
    new SecurePendingRevocationQueue(),
  );
  const appLock = new AppLock(
    new SecureAppLockSettings(),
    new ExpoDeviceAuthenticator(),
    () => sessionStore.current() !== null,
  );

  // Leitura offline (KAN-40): respostas guardadas cifradas, por usuário.
  const connection = new ConnectionMonitor();
  const responseCache = new EncryptedResponseCache(
    expoCipherDriver,
    expoCacheFilesDriver(),
    expoSecureStoreDriver,
    SECURE_KEYS.offlineCacheKey,
  );

  // Sessão encerrada (sair, excluir a conta ou expirada): nada a proteger e nada guardado até o próximo login.
  sessionStore.subscribe(() => {
    if (sessionStore.current() === null) appLock.release();
  });
  clearOfflineDataOnSessionEnd(sessionStore, connection, responseCache);

  configureApiClient({
    baseUrl: config.apiUrl,
    getAccessToken: () => sessionManager.getAccessToken(),
    onUnauthorized: (rejected) => sessionManager.handleUnauthorized(rejected),
    fetch: createOfflineFetch({
      fetch: (input, init) => fetch(input, init),
      cache: responseCache,
      monitor: connection,
      userId: () => sessionStore.current()?.user.id,
    }),
  });

  // Sem conexão: pergunta de tempos em tempos (e ao voltar para o app) se o servidor voltou.
  const reconnect = startReconnectProbe(connection, (signal) =>
    fetch(`${config.apiUrl}/api/v1/about`, { signal }),
  );
  AppState.addEventListener('change', (state) => {
    if (state === 'active') void reconnect.checkNow();
  });

  return {
    sessionStore,
    signIn: new SignIn(authGateway, new ApiCurrentUserGateway(), sessionManager),
    signOut: () => sessionManager.signOut(),
    appLock,
    household: new HouseholdService(new ApiHouseholdGateway(), sessionManager),
    accounts: new AccountService(new ApiAccountGateway()),
    catalog: new CatalogService(new ApiCatalogGateway()),
    // "Hoje" é o dia no aparelho: é o que a pessoa vê no calendário.
    transactions: new TransactionService(new ApiTransactionGateway(), () => isoDate(new Date())),
    summary: new ApiSummaryGateway(),
    charts: new ApiChartGateway(),
    imports: new ApiImportGateway(statementUpload),
    pickFile: pickStatementFile,
    connection,
    bootstrap: async () => {
      await sessionManager.restore();
      await appLock.initialize();
    },
  };
};
