import {
  type Account,
  type AccountDraft,
  type AccountError,
  type AccountGateway,
  AccountService,
  AppLock,
  type AuthorizationMode,
  domainError,
  err,
  type Household,
  type HouseholdError,
  type HouseholdInvite,
  InMemorySessionStore,
  Money,
  ok,
  type Result,
  type Session,
  type SignInError,
  type UnlockOutcome,
} from '@bruzfin/core';
import type { AppDependencies } from '../composition/dependencies';

export const testSession: Session = {
  tokens: { accessToken: 'access-token', expiresAt: 1_800_000_000_000 },
  user: {
    id: '019a0000-0000-7000-8000-000000000001',
    email: 'usuario@bruzfin.local',
    name: 'Usuário de Teste',
    household: {
      id: '019a0000-0000-7000-8000-0000000000a1',
      name: 'Lar de Usuário',
      role: 'OWNER',
    },
  },
};

export const testHousehold: Household = {
  id: '019a0000-0000-7000-8000-0000000000a1',
  name: 'Lar de Usuário',
  role: 'OWNER',
  members: [
    {
      id: testSession.user.id,
      email: 'usuario@bruzfin.local',
      name: 'Usuário de Teste',
      role: 'OWNER',
      joinedAt: '2026-11-27T12:00:00Z',
    },
  ],
};

export const otherHousehold: Household = {
  id: '019a0000-0000-7000-8000-0000000000b2',
  name: 'Casa da família',
  role: 'MEMBER',
  members: [
    {
      id: '019a0000-0000-7000-8000-000000000002',
      email: 'dona@bruzfin.local',
      name: 'Dona do Lar',
      role: 'OWNER',
      joinedAt: '2026-11-20T12:00:00Z',
    },
    {
      id: testSession.user.id,
      email: 'usuario@bruzfin.local',
      name: 'Usuário de Teste',
      role: 'MEMBER',
      joinedAt: '2026-11-27T13:00:00Z',
    },
  ],
};

export const testChecking: Account = {
  id: 'acc-checking',
  type: 'CHECKING',
  name: 'Conta corrente',
  visibility: 'SHARED',
  ownedByMe: true,
  includeInTotal: true,
  balance: Money.fromCents(542018),
  card: null,
};

export const testCard: Account = {
  id: 'acc-card',
  type: 'CREDIT_CARD',
  name: 'Cartão da casa',
  visibility: 'SHARED',
  ownedByMe: false,
  includeInTotal: true,
  balance: null,
  card: {
    creditLimit: Money.fromCents(500000),
    closingDay: 10,
    dueDay: 17,
    paymentAccountId: 'acc-checking',
  },
};

export const testInvite: HouseholdInvite = {
  code: 'ABCD-1230',
  expiresAt: Date.parse('2026-11-29T17:30:00Z'),
};

type SignInOutcome = 'success' | 'cancelled' | 'failed';

type FakeOptions = {
  /** Contas já cadastradas na "API". */
  accounts?: readonly Account[];
  /** Sessão já em memória antes de renderizar. */
  signedIn?: boolean;
  /** Sessão "salva no Keystore": aparece só depois do bootstrap. */
  restoredSession?: boolean;
  /** Bloqueio com biometria/PIN ligado. */
  appLockEnabled?: boolean;
  /** Resultado da biometria/PIN. */
  unlockOutcome?: UnlockOutcome;
  /** Aparelho tem biometria ou PIN configurado. */
  deviceAuthAvailable?: boolean;
};

/** Dependências falsas: login, sessão e bloqueio respondem com o desfecho pedido, sem navegador nem rede. */
export const createFakeDependencies = (
  outcome: SignInOutcome = 'success',
  options: FakeOptions = {},
) => {
  const sessionStore = new InMemorySessionStore();
  if (options.signedIn) sessionStore.save(testSession);

  const execute = jest.fn(
    async ({ mode: _mode }: { mode: AuthorizationMode }): Promise<Result<Session, SignInError>> => {
      if (outcome === 'cancelled') return err(domainError('auth.cancelled', 'Login cancelado.'));
      if (outcome === 'failed') {
        return err(
          domainError(
            'auth.failed',
            'Não foi possível entrar. Verifique sua conexão e tente novamente.',
          ),
        );
      }
      sessionStore.save(testSession);
      return ok(testSession);
    },
  );

  let lockEnabled = options.appLockEnabled ?? false;
  const authenticate = jest.fn(async (_prompt: string) => options.unlockOutcome ?? 'success');
  const appLock = new AppLock(
    {
      isEnabled: async () => lockEnabled,
      setEnabled: async (value) => {
        lockEnabled = value;
      },
    },
    { isAvailable: async () => options.deviceAuthAvailable ?? true, authenticate },
    () => sessionStore.current() !== null,
  );
  sessionStore.subscribe(() => {
    if (sessionStore.current() === null) appLock.release();
  });

  const signOut = jest.fn(async () => {
    sessionStore.clear('signed-out');
  });

  const bootstrap = jest.fn(async () => {
    if (options.restoredSession) sessionStore.save(testSession);
    await appLock.initialize();
  });

  const householdError = (code: HouseholdError['code'], message: string) =>
    err(domainError(code, message));
  const household = {
    load: jest.fn(async (): Promise<Result<Household, HouseholdError>> => ok(testHousehold)),
    rename: jest.fn(
      async (name: string): Promise<Result<Household, HouseholdError>> =>
        ok({ ...testHousehold, name: name.trim() }),
    ),
    createInvite: jest.fn(
      async (): Promise<Result<HouseholdInvite, HouseholdError>> => ok(testInvite),
    ),
    acceptInvite: jest.fn(
      async (_code: string): Promise<Result<Household, HouseholdError>> => ok(otherHousehold),
    ),
  };

  const accountRows: Account[] = [...(options.accounts ?? [])];
  let nextAccountId = 1;
  const fromDraft = (id: string, draft: AccountDraft): Account => ({
    id,
    type: draft.type,
    name: draft.name,
    visibility: draft.visibility,
    ownedByMe: true,
    includeInTotal: draft.includeInTotal,
    balance: draft.balance,
    card: draft.card,
  });
  /** Gateway em memória: as telas usam o `AccountService` de verdade (validação inclusa). */
  const accountsGateway = {
    list: jest.fn(
      async (): Promise<Result<readonly Account[], AccountError>> => ok([...accountRows]),
    ),
    create: jest.fn(async (draft: AccountDraft): Promise<Result<Account, AccountError>> => {
      const account = fromDraft(`acc-${nextAccountId++}`, draft);
      accountRows.push(account);
      return ok(account);
    }),
    update: jest.fn(
      async (id: string, draft: AccountDraft): Promise<Result<Account, AccountError>> => {
        const index = accountRows.findIndex((a) => a.id === id);
        const current = accountRows[index];
        if (!current) return err(domainError('account.not-found', 'Conta não encontrada.'));
        const account = { ...fromDraft(id, draft), ownedByMe: current.ownedByMe };
        accountRows[index] = account;
        return ok(account);
      },
    ),
    remove: jest.fn(async (id: string): Promise<Result<void, AccountError>> => {
      const index = accountRows.findIndex((a) => a.id === id);
      if (index >= 0) accountRows.splice(index, 1);
      return ok(undefined);
    }),
  } satisfies AccountGateway;
  const accountError = (code: AccountError['code'], message: string) =>
    err(domainError(code, message));

  const dependencies: AppDependencies = {
    sessionStore,
    signIn: { execute },
    signOut,
    appLock,
    household,
    accounts: new AccountService(accountsGateway),
    bootstrap,
  };
  return {
    dependencies,
    sessionStore,
    execute,
    signOut,
    appLock,
    authenticate,
    bootstrap,
    household,
    householdError,
    accountsGateway,
    accountRows,
    accountError,
  };
};
