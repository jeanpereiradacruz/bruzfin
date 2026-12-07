import { ConnectionMonitor, InMemorySessionStore, type Session } from '@bruzfin/core';
import { clearOfflineDataOnSessionEnd } from './clearOnSessionEnd';

const session: Session = {
  tokens: { accessToken: 'a', refreshToken: 'r', idToken: 'i', expiresAt: 1 },
  user: { id: 'u', email: 'usuario@bruzfin.local', name: null, household: null },
};

describe('clearOfflineDataOnSessionEnd', () => {
  it.each(['signed-out', 'expired'] as const)(
    'apaga o cache ao encerrar a sessão (%s)',
    (reason) => {
      const sessions = new InMemorySessionStore();
      const connection = new ConnectionMonitor();
      const cache = { clear: jest.fn(async () => {}) };
      clearOfflineDataOnSessionEnd(sessions, connection, cache);

      sessions.save(session);
      expect(cache.clear).not.toHaveBeenCalled();
      connection.unreachable(1);

      sessions.clear(reason);
      expect(cache.clear).toHaveBeenCalledTimes(1);
      expect(connection.state().online).toBe(true);
    },
  );
});
