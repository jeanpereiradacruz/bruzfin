import { describe, expect, it, vi } from 'vitest';
import { ConnectionMonitor, offlineLabel } from './connection-monitor';

describe('ConnectionMonitor', () => {
  it('fica offline com a data do dado mais antigo do cache e volta na primeira resposta', () => {
    const monitor = new ConnectionMonitor();
    const listener = vi.fn();
    monitor.subscribe(listener);

    monitor.unreachable(null);
    expect(monitor.state()).toEqual({ online: false, updatedAt: null });
    monitor.unreachable(2_000);
    monitor.unreachable(1_000);
    monitor.unreachable(3_000);
    expect(monitor.state()).toEqual({ online: false, updatedAt: 1_000 });
    expect(listener).toHaveBeenCalledTimes(3);

    monitor.reachable();
    monitor.reachable();
    expect(monitor.state()).toEqual({ online: true });
    expect(listener).toHaveBeenCalledTimes(4);
  });

  it('reset volta ao estado conectado', () => {
    const monitor = new ConnectionMonitor();
    monitor.unreachable(1);
    monitor.reset();
    expect(monitor.state().online).toBe(true);
  });
});

describe('offlineLabel', () => {
  const now = new Date(2026, 11, 7, 18, 0).getTime();

  it('hoje, outro dia e outro ano', () => {
    expect(offlineLabel({ online: true }, now)).toBeNull();
    expect(offlineLabel({ online: false, updatedAt: null }, now)).toBe('Sem conexão');
    expect(
      offlineLabel({ online: false, updatedAt: new Date(2026, 11, 7, 15, 42).getTime() }, now),
    ).toBe('Sem conexão · atualizado hoje às 15:42');
    expect(
      offlineLabel({ online: false, updatedAt: new Date(2026, 11, 5, 9, 5).getTime() }, now),
    ).toBe('Sem conexão · atualizado em 05/12 às 09:05');
    expect(
      offlineLabel({ online: false, updatedAt: new Date(2025, 0, 2, 7, 0).getTime() }, now),
    ).toBe('Sem conexão · atualizado em 02/01/2025 às 07:00');
  });
});
