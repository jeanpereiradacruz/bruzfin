import type { Result } from '@bruzfin/core';
import { useFocusEffect } from 'expo-router';
import { useCallback, useRef, useState } from 'react';
import { useDependencies } from '../../composition/AppProviders';
import { onReconnect } from './useConnection';

export type RemoteState<T, E> =
  | { readonly status: 'loading' }
  | { readonly status: 'error'; readonly error: E }
  | { readonly status: 'ready'; readonly value: T };

/**
 * Carrega dados da API sempre que a tela volta a ficar visível (outro membro do lar pode ter mudado algo).
 * `load` precisa ser estável (`useCallback`): quando ele muda (ex.: outro mês), mostra o carregando de novo;
 * ao só voltar para a tela, atualiza sem piscar.
 */
export function useRemote<T, E>(
  load: () => Promise<Result<T, E>>,
): { readonly state: RemoteState<T, E>; readonly reload: () => Promise<void> } {
  const { connection } = useDependencies();
  const [state, setState] = useState<RemoteState<T, E>>({ status: 'loading' });
  const focused = useRef(false);
  const current = useRef(load);
  const shown = useRef<(() => Promise<Result<T, E>>) | null>(null);

  current.current = load;

  const reload = useCallback(async () => {
    const requested = current.current;
    if (shown.current !== requested) setState({ status: 'loading' });
    const result = await requested();
    // Resposta atrasada de um mês anterior, ou tela já fora de foco: descarta.
    if (!focused.current || current.current !== requested) return;
    shown.current = requested;
    setState(
      result.ok
        ? { status: 'ready', value: result.value }
        : { status: 'error', error: result.error },
    );
  }, []);

  // `load` entra nas dependências para recarregar quando ele muda (outro mês, outro filtro).
  // biome-ignore lint/correctness/useExhaustiveDependencies: load é o gatilho da recarga
  const onFocus = useCallback(() => {
    focused.current = true;
    void reload();
    // O servidor voltou: troca o que veio do cache pelo dado atual.
    const stop = onReconnect(connection, () => void reload());
    return () => {
      focused.current = false;
      stop();
    };
  }, [reload, load, connection]);
  useFocusEffect(onFocus);

  return { state, reload };
}
