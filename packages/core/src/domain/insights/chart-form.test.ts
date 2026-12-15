import { describe, expect, it } from 'vitest';
import {
  changeChartForm,
  chartConfigOf,
  chartFormOf,
  dataUnavailable,
  emptyChartForm,
  groupingUnavailable,
  typeUnavailable,
  validateChartForm,
} from './chart-form';

const empty = emptyChartForm('2026-12');

describe('formulário de gráfico', () => {
  it('começa com rosca de saídas por categoria no mês; personalizado já sugere 6 meses', () => {
    expect(empty).toMatchObject({
      type: 'DONUT',
      data: 'OUT',
      groupBy: 'CATEGORY',
      period: 'THIS_MONTH',
    });
    expect([empty.from, empty.to]).toEqual(['2026-07', '2026-12']);
  });

  it('opções que não combinam têm explicação', () => {
    expect(dataUnavailable('BALANCE', empty)).toMatch(/barras ou linha/);
    expect(
      typeUnavailable('DONUT', { ...empty, type: 'BAR', data: 'BALANCE', groupBy: 'NONE' }),
    ).toMatch(/barras ou linha/);
    expect(
      groupingUnavailable('TAG', { ...empty, type: 'BAR', data: 'IN_OUT', groupBy: 'NONE' }),
    ).toMatch(/dois grupos/);
    expect(groupingUnavailable('NONE', empty)).toMatch(/rosca precisa/);
    expect(groupingUnavailable('NONE', { ...empty, data: 'IN_OUT' })).toBeNull();
    expect(groupingUnavailable('TAG', empty)).toBeNull();
  });

  it('mudar uma opção acerta as outras para combinar', () => {
    const balance = changeChartForm({ ...empty, type: 'LINE' }, { data: 'BALANCE' });
    expect(balance.groupBy).toBe('NONE');
    const donut = changeChartForm({ ...empty, type: 'BAR', groupBy: 'NONE' }, { type: 'DONUT' });
    expect(donut.groupBy).toBe('CATEGORY');
    const inOutDonut = changeChartForm(empty, { data: 'IN_OUT' });
    expect(inOutDonut).toMatchObject({ type: 'DONUT', groupBy: 'NONE' });
    expect(chartConfigOf(inOutDonut)).not.toBeNull();
  });

  it('valida nome e período personalizado; meses só vão no personalizado', () => {
    expect(validateChartForm(empty)).toEqual({
      ok: false,
      errors: { name: 'Dê um nome ao gráfico.' },
    });
    expect(validateChartForm({ ...empty, name: 'x'.repeat(41) })).toMatchObject({ ok: false });

    const custom = { ...empty, name: '  Gastos   do ano ', period: 'CUSTOM' as const };
    expect(validateChartForm({ ...custom, from: '2026-05', to: '2026-04' })).toEqual({
      ok: false,
      errors: { period: 'O mês inicial precisa vir antes do final.' },
    });
    expect(validateChartForm({ ...custom, from: '2024-01', to: '2026-01' })).toMatchObject({
      ok: false,
      errors: { period: 'Escolha até 24 meses.' },
    });
    expect(validateChartForm({ ...custom, from: '2025-01', to: '2026-12' })).toEqual({
      ok: true,
      value: {
        name: 'Gastos do ano',
        config: {
          type: 'DONUT',
          data: 'OUT',
          groupBy: 'CATEGORY',
          period: 'CUSTOM',
          from: '2025-01',
          to: '2026-12',
        },
      },
    });
    expect(chartConfigOf({ ...empty, from: '2026-05', to: '2026-04' })?.from).toBeNull();
  });

  it('editar abre com a configuração salva', () => {
    const form = chartFormOf(
      {
        id: 'c1',
        name: 'Semestre',
        config: {
          type: 'LINE',
          data: 'OUT',
          groupBy: 'NONE',
          period: 'CUSTOM',
          from: '2026-01',
          to: '2026-06',
        },
      },
      '2026-12',
    );
    expect(form).toEqual({
      name: 'Semestre',
      type: 'LINE',
      data: 'OUT',
      groupBy: 'NONE',
      period: 'CUSTOM',
      from: '2026-01',
      to: '2026-06',
    });
  });
});
