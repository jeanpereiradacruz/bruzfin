import type { ConnectionMonitor, SessionStore } from '@bruzfin/core';
import type { ResponseCache } from './EncryptedResponseCache';

/**
 * Sessão encerrada (sair, excluir a conta ou sessão expirada): apaga o cache offline e a chave dele, e o aviso de
 * sem conexão some. O próximo usuário do aparelho começa do zero.
 */
export const clearOfflineDataOnSessionEnd = (
  sessions: Pick<SessionStore, 'current' | 'subscribe'>,
  connection: Pick<ConnectionMonitor, 'reset'>,
  cache: Pick<ResponseCache, 'clear'>,
): (() => void) =>
  sessions.subscribe(() => {
    if (sessions.current() !== null) return;
    connection.reset();
    void cache.clear().catch(() => {});
  });
