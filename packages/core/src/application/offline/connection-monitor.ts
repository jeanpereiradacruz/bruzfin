/**
 * Estado da conexão com o servidor do BruzFin, deduzido das próprias requisições: o app fica "sem conexão" quando
 * a API não responde (sem internet, computador do servidor desligado, proxy sem a API) e volta a "conectado" na
 * primeira resposta. Não usa o estado do Wi-Fi: com internet e o servidor fora do ar, o app também está offline.
 */
export type ConnectionState =
  | { readonly online: true }
  | {
      readonly online: false;
      /** Quando foram salvos os dados mais antigos mostrados do cache; `null` = nada do cache. */
      readonly updatedAt: number | null;
    };

const ONLINE: ConnectionState = { online: true };

export class ConnectionMonitor {
  private current: ConnectionState = ONLINE;
  private readonly listeners = new Set<() => void>();

  state(): ConnectionState {
    return this.current;
  }

  subscribe(listener: () => void): () => void {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  }

  /** O servidor respondeu. */
  reachable(): void {
    if (!this.current.online) this.set(ONLINE);
  }

  /**
   * O servidor não respondeu; `cachedAt` é quando foi salvo o dado do cache mostrado no lugar (ou `null`).
   * O aviso mostra o dado mais antigo da tela: é o que pode estar mais desatualizado.
   */
  unreachable(cachedAt: number | null): void {
    const previous = this.current.online ? null : this.current.updatedAt;
    const updatedAt =
      previous === null ? cachedAt : cachedAt === null ? previous : Math.min(previous, cachedAt);
    if (!this.current.online && this.current.updatedAt === updatedAt) return;
    this.set({ online: false, updatedAt });
  }

  /** Fim da sessão: o próximo usuário começa sem o estado do anterior. */
  reset(): void {
    this.set(ONLINE);
  }

  private set(state: ConnectionState): void {
    this.current = state;
    for (const listener of [...this.listeners]) listener();
  }
}

const pad = (n: number) => String(n).padStart(2, '0');

/** "Sem conexão · atualizado hoje às 15:42", "… em 05/12 às 09:10" ou só "Sem conexão" (no fuso do aparelho). */
export const offlineLabel = (state: ConnectionState, now: number): string | null => {
  if (state.online) return null;
  if (state.updatedAt === null) return 'Sem conexão';
  const at = new Date(state.updatedAt);
  const today = new Date(now);
  const time = `${pad(at.getHours())}:${pad(at.getMinutes())}`;
  const sameDay =
    at.getFullYear() === today.getFullYear() &&
    at.getMonth() === today.getMonth() &&
    at.getDate() === today.getDate();
  const day = sameDay
    ? 'hoje'
    : `em ${pad(at.getDate())}/${pad(at.getMonth() + 1)}${at.getFullYear() === today.getFullYear() ? '' : `/${at.getFullYear()}`}`;
  return `Sem conexão · atualizado ${day} às ${time}`;
};
