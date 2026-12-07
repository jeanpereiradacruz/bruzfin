import type { ConnectionMonitor } from '@bruzfin/core';
import type { ResponseCache } from './EncryptedResponseCache';

/** O que a leitura offline guarda: o que o Início, as Contas e os Cadastros mostram. */
const CACHEABLE =
  /^\/api\/v1\/(me|household|accounts|transactions|summary|categories|merchants|tags)(\/|\?|$)/;
/** Proxy (nginx / Tailscale Funnel) respondeu, mas sem a API atrás: conta como servidor fora do ar. */
const UNREACHABLE = new Set([502, 503, 504]);
export const OFFLINE_HEADER = 'X-Bruzfin-Offline';

export type OfflineFetchOptions = {
  readonly fetch: typeof fetch;
  readonly cache: ResponseCache;
  readonly monitor: ConnectionMonitor;
  /** Dono do cache: sem usuário (fora da sessão), nada é lido nem gravado. */
  readonly userId: () => string | null | undefined;
  readonly now?: () => number;
  /** Servidor que não responde neste tempo conta como fora do ar. */
  readonly timeoutMs?: number;
};

const pathOf = (input: RequestInfo | URL): string =>
  String(input instanceof Request ? input.url : input).replace(/^[a-z]+:\/\/[^/]+/i, '');

/**
 * `fetch` do cliente da API com leitura offline: guarda (cifradas) as respostas 200 das consultas e, quando o
 * servidor não responde, devolve a última guardada e avisa o `ConnectionMonitor`. Gravações (POST/PUT/DELETE)
 * nunca são guardadas nem simuladas: sem servidor, elas falham como antes.
 */
export const createOfflineFetch = ({
  fetch: base,
  cache,
  monitor,
  userId,
  now = Date.now,
  timeoutMs = 15_000,
}: OfflineFetchOptions): typeof fetch => {
  return async (input, init) => {
    const method = (
      init?.method ?? (input instanceof Request ? input.method : 'GET')
    ).toUpperCase();
    const path = pathOf(input);
    const user = userId();
    const key = method === 'GET' && user && CACHEABLE.test(path) ? `${user}:${path}` : null;

    const fallback = async (failure: () => Response | never): Promise<Response> => {
      const entry = key ? await cache.read(key) : null;
      // Saiu da conta enquanto lia: não mostra dado de outra sessão.
      if (entry && userId() === user) {
        monitor.unreachable(entry.savedAt);
        return new Response(entry.body, {
          status: 200,
          headers: { 'Content-Type': 'application/json', [OFFLINE_HEADER]: String(entry.savedAt) },
        });
      }
      monitor.unreachable(null);
      return failure();
    };

    let response: Response;
    const controller = init?.signal ? null : new AbortController();
    const timer = controller ? setTimeout(() => controller.abort(), timeoutMs) : null;
    try {
      response = await base(input, controller ? { ...init, signal: controller.signal } : init);
    } catch (error) {
      return fallback(() => {
        throw error;
      });
    } finally {
      if (timer) clearTimeout(timer);
    }

    if (UNREACHABLE.has(response.status)) return fallback(() => response);
    monitor.reachable();

    if (key && response.status === 200) {
      const body = await response.text();
      if (userId() === user) void cache.write(key, { body, savedAt: now() }).catch(() => {});
      return new Response(body, { status: 200, headers: response.headers });
    }
    return response;
  };
};

/**
 * Enquanto offline, pergunta ao servidor de tempos em tempos se ele voltou (qualquer resposta HTTP da API serve,
 * até um 401). Também tenta na hora quando o app volta ao primeiro plano (`checkNow`).
 */
export const startReconnectProbe = (
  monitor: ConnectionMonitor,
  probe: () => Promise<Response>,
  intervalMs = 20_000,
): { readonly checkNow: () => Promise<void>; readonly stop: () => void } => {
  let timer: ReturnType<typeof setInterval> | null = null;
  let checking = false;

  const checkNow = async () => {
    if (monitor.state().online || checking) return;
    checking = true;
    try {
      const response = await probe();
      if (!UNREACHABLE.has(response.status)) monitor.reachable();
    } catch {
      // continua offline
    } finally {
      checking = false;
    }
  };

  const sync = () => {
    if (!monitor.state().online && timer === null)
      timer = setInterval(() => void checkNow(), intervalMs);
    if (monitor.state().online && timer !== null) {
      clearInterval(timer);
      timer = null;
    }
  };
  const unsubscribe = monitor.subscribe(sync);
  sync();

  return {
    checkNow,
    stop: () => {
      unsubscribe();
      if (timer !== null) clearInterval(timer);
      timer = null;
    },
  };
};
