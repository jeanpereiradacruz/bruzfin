import type { Account, AccountError } from '@bruzfin/core';
import { useFocusEffect } from 'expo-router';
import { useCallback, useRef, useState } from 'react';
import { useDependencies } from '../../composition/AppProviders';

export type AccountsState =
  | { readonly status: 'loading' }
  | { readonly status: 'error'; readonly error: AccountError }
  | { readonly status: 'ready'; readonly accounts: readonly Account[] };

/** Contas e cartões visíveis para o usuário, recarregados sempre que a tela volta a ficar visível. */
export function useAccounts(): {
  readonly state: AccountsState;
  readonly reload: () => Promise<void>;
} {
  const { accounts: service } = useDependencies();
  const [state, setState] = useState<AccountsState>({ status: 'loading' });
  const active = useRef(false);
  const loaded = useRef(false);

  const reload = useCallback(async () => {
    // Na primeira carga mostra o carregando; ao voltar de outra tela, atualiza sem piscar.
    if (!loaded.current) setState({ status: 'loading' });
    const result = await service.list();
    if (!active.current) return;
    if (result.ok) loaded.current = true;
    setState(
      result.ok
        ? { status: 'ready', accounts: result.value }
        : { status: 'error', error: result.error },
    );
  }, [service]);

  useFocusEffect(
    useCallback(() => {
      active.current = true;
      void reload();
      return () => {
        active.current = false;
      };
    }, [reload]),
  );

  return { state, reload };
}
