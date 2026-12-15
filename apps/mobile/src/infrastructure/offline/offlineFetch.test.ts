import { ConnectionMonitor } from '@bruzfin/core';
import type { CacheEntry, ResponseCache } from './EncryptedResponseCache';
import { createOfflineFetch, OFFLINE_HEADER, startReconnectProbe } from './offlineFetch';

const memoryCache = () => {
  const entries = new Map<string, CacheEntry>();
  const cache: ResponseCache = {
    read: async (key) => entries.get(key) ?? null,
    write: async (key, entry) => {
      entries.set(key, entry);
    },
    clear: async () => entries.clear(),
  };
  return { entries, cache };
};

const API = 'https://bruzfin.exemplo.ts.net';
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });

const setup = (user: string | null = 'user-1') => {
  const base = jest.fn<Promise<Response>, [RequestInfo | URL, RequestInit | undefined]>();
  const { entries, cache } = memoryCache();
  const monitor = new ConnectionMonitor();
  let currentUser = user;
  const offlineFetch = createOfflineFetch({
    fetch: base as unknown as typeof fetch,
    cache,
    monitor,
    userId: () => currentUser,
    now: () => 1_000,
  });
  return {
    base,
    entries,
    monitor,
    offlineFetch,
    signOut: () => {
      currentUser = null;
    },
  };
};

const flush = () => new Promise<void>((resolve) => setTimeout(resolve, 0));

describe('createOfflineFetch', () => {
  it('guarda consultas 200 por usuário e endereço; gravações e outros endereços não', async () => {
    const { base, entries, offlineFetch } = setup();
    base.mockResolvedValueOnce(json(200, [{ id: 'a' }]));
    const response = await offlineFetch(`${API}/api/v1/accounts`);
    expect(await response.json()).toEqual([{ id: 'a' }]);

    base.mockResolvedValueOnce(json(201, { id: 'b' }));
    await offlineFetch(`${API}/api/v1/accounts`, { method: 'POST', body: '{}' });
    base.mockResolvedValueOnce(json(200, {}));
    await offlineFetch(`${API}/api/v1/about`);
    base.mockResolvedValueOnce(json(404, {}));
    await offlineFetch(`${API}/api/v1/transactions/x`);
    base.mockResolvedValueOnce(json(200, { months: [], series: [] }));
    await offlineFetch(
      `${API}/api/v1/charts/data?type=BAR&data=OUT&groupBy=NONE&period=THIS_MONTH&scope=MINE`,
    );
    await flush();

    expect([...entries.keys()]).toEqual([
      'user-1:/api/v1/accounts',
      'user-1:/api/v1/charts/data?type=BAR&data=OUT&groupBy=NONE&period=THIS_MONTH&scope=MINE',
    ]);
    expect(entries.get('user-1:/api/v1/accounts')).toEqual({
      body: '[{"id":"a"}]',
      savedAt: 1_000,
    });
  });

  it('sem servidor (erro de rede ou 502/503/504), devolve o cache e avisa', async () => {
    const { base, entries, monitor, offlineFetch } = setup();
    entries.set('user-1:/api/v1/summary?month=2026-12&scope=MINE', {
      body: '{"ok":1}',
      savedAt: 500,
    });

    base.mockRejectedValueOnce(new TypeError('Network request failed'));
    const cached = await offlineFetch(`${API}/api/v1/summary?month=2026-12&scope=MINE`);
    expect(cached.status).toBe(200);
    expect(cached.headers.get(OFFLINE_HEADER)).toBe('500');
    expect(await cached.json()).toEqual({ ok: 1 });
    expect(monitor.state()).toEqual({ online: false, updatedAt: 500 });

    // "Lar" é outro endereço: sem cache dele, falha como antes.
    base.mockResolvedValueOnce(json(502, {}));
    const missing = await offlineFetch(`${API}/api/v1/summary?month=2026-12&scope=HOUSEHOLD`);
    expect(missing.status).toBe(502);

    base.mockResolvedValueOnce(json(200, []));
    await offlineFetch(`${API}/api/v1/tags`);
    expect(monitor.state()).toEqual({ online: true });
  });

  it('já offline, responde do cache na hora, sem esperar a rede; sem cache, tenta a rede', async () => {
    const { base, entries, monitor, offlineFetch } = setup();
    entries.set('user-1:/api/v1/accounts', { body: '[{"id":"a"}]', savedAt: 700 });
    monitor.unreachable(900);

    const response = await offlineFetch(`${API}/api/v1/accounts`);
    expect(await response.json()).toEqual([{ id: 'a' }]);
    expect(base).not.toHaveBeenCalled();
    expect(monitor.state()).toEqual({ online: false, updatedAt: 700 });

    base.mockResolvedValueOnce(json(200, []));
    await offlineFetch(`${API}/api/v1/tags`);
    expect(base).toHaveBeenCalledTimes(1);
    expect(monitor.state().online).toBe(true);
  });

  it('gravação sem servidor falha normalmente', async () => {
    const { base, monitor, offlineFetch } = setup();
    base.mockRejectedValueOnce(new TypeError('Network request failed'));
    await expect(
      offlineFetch(`${API}/api/v1/transactions`, { method: 'POST', body: '{}' }),
    ).rejects.toThrow('Network request failed');
    expect(monitor.state().online).toBe(false);
  });

  it('fora da sessão não lê nem grava cache; cache de outro usuário não aparece', async () => {
    const { base, entries, offlineFetch, signOut } = setup('user-2');
    entries.set('user-1:/api/v1/accounts', { body: '[{"secreta":1}]', savedAt: 1 });
    base.mockRejectedValueOnce(new TypeError('offline'));
    await expect(offlineFetch(`${API}/api/v1/accounts`)).rejects.toThrow('offline');

    signOut();
    base.mockResolvedValueOnce(json(200, []));
    await offlineFetch(`${API}/api/v1/accounts`);
    await flush();
    expect([...entries.keys()]).toEqual(['user-1:/api/v1/accounts']);
  });

  it('servidor que não responde a tempo conta como fora do ar', async () => {
    jest.useFakeTimers();
    try {
      const base = jest.fn(
        (_input: RequestInfo | URL, init?: RequestInit) =>
          new Promise<Response>((_resolve, reject) => {
            init?.signal?.addEventListener('abort', () => reject(new Error('aborted')));
          }),
      );
      const monitor = new ConnectionMonitor();
      const offlineFetch = createOfflineFetch({
        fetch: base as unknown as typeof fetch,
        cache: memoryCache().cache,
        monitor,
        userId: () => 'u',
        timeoutMs: 1_000,
      });
      const pending = offlineFetch(`${API}/api/v1/accounts`);
      jest.advanceTimersByTime(1_000);
      await expect(pending).rejects.toThrow('aborted');
      expect(monitor.state().online).toBe(false);
    } finally {
      jest.useRealTimers();
    }
  });
});

describe('startReconnectProbe', () => {
  it('sondagem que não responde é cancelada e não trava as próximas', async () => {
    jest.useFakeTimers();
    try {
      const monitor = new ConnectionMonitor();
      const probe = jest
        .fn<Promise<Response>, [AbortSignal]>()
        .mockImplementationOnce(
          (signal) =>
            new Promise((_resolve, reject) => {
              signal.addEventListener('abort', () => reject(new Error('aborted')));
            }),
        )
        .mockResolvedValueOnce(json(200, {}));
      const handle = startReconnectProbe(monitor, probe, 60_000, 1_000);
      monitor.unreachable(null);

      const first = handle.checkNow();
      jest.advanceTimersByTime(1_000);
      await first;
      expect(monitor.state().online).toBe(false);

      await handle.checkNow();
      expect(monitor.state().online).toBe(true);
      handle.stop();
    } finally {
      jest.useRealTimers();
    }
  });

  it('enquanto offline, pergunta ao servidor; qualquer resposta da API volta ao normal', async () => {
    jest.useFakeTimers();
    try {
      const monitor = new ConnectionMonitor();
      const probe = jest
        .fn<Promise<Response>, [AbortSignal]>()
        .mockRejectedValueOnce(new Error('offline'))
        .mockResolvedValueOnce(json(503, {}))
        .mockResolvedValueOnce(json(401, {}));
      const handle = startReconnectProbe(monitor, probe, 1_000);

      jest.advanceTimersByTime(5_000);
      expect(probe).not.toHaveBeenCalled();

      monitor.unreachable(null);
      for (let i = 0; i < 3; i++) {
        jest.advanceTimersByTime(1_000);
        await Promise.resolve();
        await Promise.resolve();
      }
      expect(probe).toHaveBeenCalledTimes(3);
      expect(monitor.state().online).toBe(true);

      jest.advanceTimersByTime(5_000);
      expect(probe).toHaveBeenCalledTimes(3);
      handle.stop();
    } finally {
      jest.useRealTimers();
    }
  });
});
