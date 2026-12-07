import type { ConnectionMonitor, ConnectionState } from '@bruzfin/core';
import { useCallback, useSyncExternalStore } from 'react';
import { useDependencies } from '../../composition/AppProviders';

/** Estado da conexão com o servidor (atualiza a tela quando muda). */
export function useConnection(): ConnectionState {
  const { connection } = useDependencies();
  const subscribe = useCallback(
    (listener: () => void) => connection.subscribe(listener),
    [connection],
  );
  return useSyncExternalStore(subscribe, () => connection.state());
}

/** Chama `callback` quando o servidor volta a responder; devolve o cancelamento. */
export const onReconnect = (
  monitor: Pick<ConnectionMonitor, 'state' | 'subscribe'>,
  callback: () => void,
): (() => void) => {
  let online = monitor.state().online;
  return monitor.subscribe(() => {
    const now = monitor.state().online;
    if (now && !online) callback();
    online = now;
  });
};
