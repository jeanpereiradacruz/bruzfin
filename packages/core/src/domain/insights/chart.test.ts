import { describe, expect, it } from 'vitest';
import { Money } from '../money/money';
import {
  axisLabel,
  type ChartConfig,
  type ChartResult,
  type ChartSeries,
  chartDescription,
  chartMonths,
  chartScale,
  chartSubtitle,
  donutSlices,
  isEmptyChart,
} from './chart';

const reais = (...values: number[]) => values.map((v) => Money.fromCents(Math.round(v * 100)));
const series = (key: string, kind: ChartSeries['kind'], ...values: number[]): ChartSeries => {
  const money = reais(...values);
  return {
    key,
    label: key,
    kind,
    values: money,
    total: money.reduce((a, b) => a.add(b), Money.zero()),
  };
};
const config = (over: Partial<ChartConfig>): ChartConfig => ({
  type: 'BAR',
  data: 'OUT',
  groupBy: 'NONE',
  period: 'THIS_MONTH',
  from: null,
  to: null,
  ...over,
});

describe('gráficos', () => {
  it('subtítulo e meses de cada período, como no design', () => {
    expect(chartSubtitle(config({ type: 'DONUT' }), '2026-11')).toBe('Rosca · Novembro 2026');
    expect(chartSubtitle(config({ period: 'LAST_6_MONTHS' }), '2026-11')).toBe(
      'Barras · últimos 6 meses',
    );
    expect(chartSubtitle(config({ type: 'LINE', period: 'THIS_YEAR' }), '2026-11')).toBe(
      'Linha · 2026',
    );
    expect(
      chartSubtitle(config({ period: 'CUSTOM', from: '2025-11', to: '2026-02' }), '2026-12'),
    ).toBe('Barras · nov 2025 a fev 2026');
    expect(chartMonths(config({ period: 'LAST_6_MONTHS' }), '2026-02')).toEqual([
      '2025-09',
      '2025-10',
      '2025-11',
      '2025-12',
      '2026-01',
      '2026-02',
    ]);
    expect(chartMonths(config({ period: 'THIS_YEAR' }), '2026-02')).toHaveLength(12);
  });

  it('rosca: percentuais inteiros que somam 100 e total no centro; só totais positivos', () => {
    const result: ChartResult = {
      months: ['2026-11'],
      series: [
        series('a', 'GROUP', 1),
        series('b', 'GROUP', 1),
        series('c', 'GROUP', 1),
        series('z', 'GROUP', 0),
      ],
    };
    const { total, slices } = donutSlices(result);
    expect(total).toEqual(Money.fromCents(300));
    expect(slices.map((s) => s.percent)).toEqual([34, 33, 33]);
    expect(slices.reduce((sum, s) => sum + s.share, 0)).toBeCloseTo(1);
    expect(donutSlices({ months: [], series: [] })).toEqual({ total: null, slices: [] });
  });

  it('escala com zero, números redondos e saldo negativo; empilhada soma o mês', () => {
    const inOut: ChartResult = {
      months: ['2026-10', '2026-11'],
      series: [series('in', 'INCOME', 8500, 8500), series('out', 'EXPENSE', 3200, 4100)],
    };
    expect(chartScale(inOut, false)).toEqual({
      min: 0,
      max: 1_000_000,
      ticks: [0, 250_000, 500_000, 750_000, 1_000_000],
    });
    const stacked = chartScale(
      { months: ['2026-11'], series: [series('a', 'GROUP', 300), series('b', 'GROUP', 450)] },
      true,
    );
    expect(stacked.max).toBe(80_000);
    const balance = chartScale(
      { months: ['2026-10', '2026-11'], series: [series('balance', 'BALANCE', -300, 900)] },
      false,
    );
    expect(balance.min).toBeLessThan(0);
    expect(balance.ticks).toContain(0);
    expect(
      chartScale({ months: ['2026-11'], series: [series('out', 'EXPENSE', 0)] }, false).max,
    ).toBe(100);
  });

  it('rótulos curtos do eixo', () => {
    expect(axisLabel(0)).toBe('R$ 0');
    expect(axisLabel(80_000)).toBe('R$ 800');
    expect(axisLabel(125_000)).toBe('R$ 1,3 mil');
    expect(axisLabel(-1_000_000)).toBe('−R$ 10 mil');
    expect(axisLabel(250_000_000)).toBe('R$ 2,5 mi');
  });

  it('descrição para o leitor de tela e gráfico vazio', () => {
    const empty: ChartResult = { months: ['2026-11'], series: [series('out', 'EXPENSE', 0)] };
    expect(isEmptyChart(empty)).toBe(true);
    expect(chartDescription('Gastos', config({}), '2026-11', empty)).toBe(
      'Gastos, Barras · Novembro 2026. Sem lançamentos neste período.',
    );

    const donut: ChartResult = {
      months: ['2026-11'],
      series: [series('Alimentação', 'GROUP', 300), series('Lazer', 'GROUP', 100)],
    };
    expect(
      chartDescription(
        'Por categoria',
        config({ type: 'DONUT', groupBy: 'CATEGORY' }),
        '2026-11',
        donut,
      ),
    ).toBe(
      'Por categoria, Rosca · Novembro 2026. Total R$ 400,00. Alimentação R$ 300,00, 75%; Lazer R$ 100,00, 25%.',
    );

    const inOut: ChartResult = {
      months: ['2026-10', '2026-11'],
      series: [series('Entradas', 'INCOME', 10, 20), series('Saídas', 'EXPENSE', 5, 0)],
    };
    expect(
      chartDescription(
        'E x S',
        config({ data: 'IN_OUT', period: 'LAST_6_MONTHS' }),
        '2026-11',
        inOut,
      ),
    ).toBe(
      'E x S, Barras · últimos 6 meses. Entradas (mais): out R$ 10,00, nov R$ 20,00; total R$ 30,00. Saídas (menos): out R$ 5,00, nov R$ 0,00; total R$ 5,00.',
    );
  });
});
