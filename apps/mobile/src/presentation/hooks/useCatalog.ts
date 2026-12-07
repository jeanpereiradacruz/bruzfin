import type { CatalogError, Category, Merchant, Tag } from '@bruzfin/core';
import { useFocusEffect } from 'expo-router';
import { useCallback, useRef, useState } from 'react';
import { useDependencies } from '../../composition/AppProviders';
import { onReconnect } from './useConnection';

export type Catalog = {
  readonly categories: readonly Category[];
  readonly merchants: readonly Merchant[];
  readonly tags: readonly Tag[];
};

export type CatalogState =
  | { readonly status: 'loading' }
  | { readonly status: 'error'; readonly error: CatalogError }
  | ({ readonly status: 'ready' } & Catalog);

/**
 * Categorias, estabelecimentos e tags do lar, recarregados sempre que a tela volta a ficar visível
 * (outro membro pode ter mudado algo). As categorias vêm primeiro: na primeira vez, a API cria as padrão.
 */
export function useCatalog(): {
  readonly state: CatalogState;
  readonly reload: () => Promise<void>;
} {
  const { catalog: service, connection } = useDependencies();
  const [state, setState] = useState<CatalogState>({ status: 'loading' });
  const active = useRef(false);
  const loaded = useRef(false);

  const reload = useCallback(async () => {
    if (!loaded.current) setState({ status: 'loading' });
    const categories = await service.categories();
    const [merchants, tags] = categories.ok
      ? await Promise.all([service.merchants(), service.tags()])
      : [undefined, undefined];
    if (!active.current) return;
    if (!categories.ok) return setState({ status: 'error', error: categories.error });
    if (merchants && !merchants.ok) return setState({ status: 'error', error: merchants.error });
    if (tags && !tags.ok) return setState({ status: 'error', error: tags.error });
    if (!merchants || !tags) return;
    loaded.current = true;
    setState({
      status: 'ready',
      categories: categories.value,
      merchants: merchants.value,
      tags: tags.value,
    });
  }, [service]);

  useFocusEffect(
    useCallback(() => {
      active.current = true;
      void reload();
      // O servidor voltou: troca o que veio do cache pelo dado atual.
      const stop = onReconnect(connection, () => void reload());
      return () => {
        active.current = false;
        stop();
      };
    }, [reload, connection]),
  );

  return { state, reload };
}
