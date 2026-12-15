import { Money } from '../money/money';
import { addMonths, monthLabel, type YearMonth } from '../transactions/dates';

export type ChartType = 'BAR' | 'LINE' | 'DONUT';
export type ChartData = 'OUT' | 'IN' | 'IN_OUT' | 'BALANCE';
export type ChartGrouping = 'NONE' | 'CATEGORY' | 'MERCHANT' | 'TAG' | 'ACCOUNT';
export type ChartPeriod = 'THIS_MONTH' | 'LAST_6_MONTHS' | 'THIS_YEAR' | 'CUSTOM';

export const CHART_TYPE_LABELS: Record<ChartType, string> = {
  BAR: 'Barras',
  LINE: 'Linha',
  DONUT: 'Rosca',
};

export const CHART_DATA_LABELS: Record<ChartData, string> = {
  OUT: 'Saídas',
  IN: 'Entradas',
  IN_OUT: 'Entradas e saídas',
  BALANCE: 'Saldo',
};

export const CHART_GROUPING_LABELS: Record<ChartGrouping, string> = {
  NONE: 'Sem agrupar',
  CATEGORY: 'Categoria',
  MERCHANT: 'Estabelecimento',
  TAG: 'Tag',
  ACCOUNT: 'Conta',
};

export const CHART_PERIOD_LABELS: Record<ChartPeriod, string> = {
  THIS_MONTH: 'Este mês',
  LAST_6_MONTHS: 'Últimos 6 meses',
  THIS_YEAR: 'Este ano',
  CUSTOM: 'Personalizado',
};

/** O que o gráfico mostra; os números vêm da API a cada vez. `from`/`to` só no período personalizado. */
export type ChartConfig = {
  readonly type: ChartType;
  readonly data: ChartData;
  readonly groupBy: ChartGrouping;
  readonly period: ChartPeriod;
  readonly from: YearMonth | null;
  readonly to: YearMonth | null;
};

/** Gráfico salvo do usuário (só ele vê), na ordem dele. */
export type Chart = {
  readonly id: string;
  readonly name: string;
  readonly config: ChartConfig;
};

export type ChartSeriesKind = 'INCOME' | 'EXPENSE' | 'BALANCE' | 'GROUP';

export type ChartSeries = {
  /** Id do grupo, ou `in`, `out`, `balance`, `none`, `others`. */
  readonly key: string;
  readonly label: string;
  readonly kind: ChartSeriesKind;
  /** Um valor por mês, na ordem de `months`. */
  readonly values: readonly Money[];
  readonly total: Money;
};

/** Números de um gráfico: "Não conta nos gastos" já está fora. Grupos do maior para o menor, "Outros" no fim. */
export type ChartResult = {
  readonly months: readonly YearMonth[];
  readonly series: readonly ChartSeries[];
};

const SHORT_MONTHS = [
  'jan',
  'fev',
  'mar',
  'abr',
  'mai',
  'jun',
  'jul',
  'ago',
  'set',
  'out',
  'nov',
  'dez',
];

/** "2026-11" vira "nov" (eixo dos gráficos). */
export const shortMonthLabel = (month: YearMonth): string =>
  SHORT_MONTHS[Number(month.slice(5, 7)) - 1] ?? month;

/** Período em texto: "Novembro 2026", "últimos 6 meses", "2026", "jan 2026 a jun 2026". */
export const periodLabel = (config: ChartConfig, current: YearMonth): string => {
  switch (config.period) {
    case 'THIS_MONTH':
      return monthLabel(current);
    case 'LAST_6_MONTHS':
      return 'últimos 6 meses';
    case 'THIS_YEAR':
      return current.slice(0, 4);
    case 'CUSTOM': {
      const from = config.from ?? current;
      const to = config.to ?? current;
      if (from === to) return monthLabel(from);
      return `${shortMonthLabel(from)} ${from.slice(0, 4)} a ${shortMonthLabel(to)} ${to.slice(0, 4)}`;
    }
  }
};

/** Subtítulo do cartão, como no design: "Rosca · Novembro 2026", "Barras · últimos 6 meses". */
export const chartSubtitle = (config: ChartConfig, current: YearMonth): string =>
  `${CHART_TYPE_LABELS[config.type]} · ${periodLabel(config, current)}`;

/** Meses do período (para mostrar o eixo antes de os números chegarem). */
export const chartMonths = (config: ChartConfig, current: YearMonth): readonly YearMonth[] => {
  const range = (from: YearMonth, to: YearMonth): YearMonth[] => {
    const months: YearMonth[] = [];
    for (let m = from; m <= to; m = addMonths(m, 1)) months.push(m);
    return months;
  };
  switch (config.period) {
    case 'THIS_MONTH':
      return [current];
    case 'LAST_6_MONTHS':
      return range(addMonths(current, -5), current);
    case 'THIS_YEAR':
      return range(`${current.slice(0, 4)}-01`, `${current.slice(0, 4)}-12`);
    case 'CUSTOM':
      return range(config.from ?? current, config.to ?? current);
  }
};

/** Sem nenhum valor diferente de zero: a tela mostra "Sem lançamentos neste período". */
export const isEmptyChart = (result: ChartResult): boolean =>
  result.series.every((s) => s.values.every((v) => v.isZero()));

/** Seta e sinal de entradas e saídas (nunca só cor). */
export const seriesMarker = (kind: ChartSeriesKind): string =>
  kind === 'INCOME' ? '▲' : kind === 'EXPENSE' ? '▼' : '';

export type DonutSlice = {
  readonly series: ChartSeries;
  /** Fração do total (0 a 1), para desenhar. */
  readonly share: number;
  /** Percentual inteiro para a legenda; soma 100 (maiores restos). */
  readonly percent: number;
};

/** Fatias da rosca a partir dos totais (só os positivos) e o total do centro. */
export const donutSlices = (
  result: ChartResult,
): { readonly total: Money | null; readonly slices: readonly DonutSlice[] } => {
  const positive = result.series.filter((s) => s.total.isPositive());
  if (positive.length === 0) return { total: null, slices: [] };
  const total = positive.reduce((sum, s) => sum.add(s.total), Money.zero());
  const exact = positive.map((s) => (s.total.cents * 100) / total.cents);
  const percents = exact.map(Math.floor);
  let missing = 100 - percents.reduce((a, b) => a + b, 0);
  const byRemainder = exact
    .map((value, index) => ({ index, remainder: value - Math.floor(value) }))
    .sort((a, b) => b.remainder - a.remainder);
  for (const { index } of byRemainder) {
    if (missing <= 0) break;
    percents[index] = (percents[index] ?? 0) + 1;
    missing -= 1;
  }
  return {
    total,
    slices: positive.map((series, index) => ({
      series,
      share: series.total.ratioTo(total),
      percent: percents[index] ?? 0,
    })),
  };
};

/** Escala do eixo em centavos: inclui o zero, termina em números "redondos" e tem `ticks` + 1 marcas. */
export type ChartScale = {
  readonly min: number;
  readonly max: number;
  readonly ticks: readonly number[];
};

const niceStep = (rough: number): number => {
  const power = 10 ** Math.floor(Math.log10(rough));
  const fraction = rough / power;
  const nice =
    fraction <= 1 ? 1 : fraction <= 2 ? 2 : fraction <= 2.5 ? 2.5 : fraction <= 5 ? 5 : 10;
  return nice * power;
};

/**
 * Escala para barras e linha. `stacked` soma as séries de cada mês (barras empilhadas).
 * Saldo pode ser negativo: aí o eixo desce abaixo de zero.
 */
export const chartScale = (result: ChartResult, stacked: boolean, ticks = 4): ChartScale => {
  let low = 0;
  let high = 0;
  result.months.forEach((_, i) => {
    if (stacked) {
      let positive = 0;
      let negative = 0;
      for (const s of result.series) {
        const cents = s.values[i]?.cents ?? 0;
        if (cents >= 0) positive += cents;
        else negative += cents;
      }
      high = Math.max(high, positive);
      low = Math.min(low, negative);
    } else {
      for (const s of result.series) {
        const cents = s.values[i]?.cents ?? 0;
        high = Math.max(high, cents);
        low = Math.min(low, cents);
      }
    }
  });
  if (high === 0 && low === 0) high = 100;
  const step = niceStep((high - low) / ticks);
  const min = Math.floor(low / step) * step;
  const max = Math.ceil(high / step) * step;
  const marks: number[] = [];
  for (let value = min; value <= max + step / 2; value += step) marks.push(Math.round(value));
  return { min, max, ticks: marks };
};

/** Valor do eixo, curto: "R$ 1,2 mil", "R$ 800", "−R$ 300". */
export const axisLabel = (cents: number): string => {
  const reais = Math.abs(cents) / 100;
  const sign = cents < 0 ? '−' : '';
  if (reais >= 1_000_000) return `${sign}R$ ${trimDecimal(reais / 1_000_000)} mi`;
  if (reais >= 1000) return `${sign}R$ ${trimDecimal(reais / 1000)} mil`;
  return `${sign}R$ ${Math.round(reais)}`;
};

const trimDecimal = (value: number): string =>
  (Math.round(value * 10) / 10).toString().replace('.', ',');

/** Texto para o leitor de tela: o que é o gráfico e os números de cada série. */
export const chartDescription = (
  name: string,
  config: ChartConfig,
  current: YearMonth,
  result: ChartResult,
): string => {
  const head = `${name}, ${chartSubtitle(config, current)}.`;
  if (isEmptyChart(result)) return `${head} Sem lançamentos neste período.`;
  if (config.type === 'DONUT') {
    const { total, slices } = donutSlices(result);
    const parts = slices.map((s) => `${s.series.label} ${s.series.total.format()}, ${s.percent}%`);
    return `${head} Total ${total?.format() ?? ''}. ${parts.join('; ')}.`;
  }
  const single = result.months.length === 1;
  const parts = result.series.map((s) => {
    const label = `${s.label}${s.kind === 'INCOME' ? ' (mais)' : s.kind === 'EXPENSE' ? ' (menos)' : ''}`;
    if (single) return `${label} ${s.values[0]?.format() ?? ''}`;
    const months = result.months
      .map((m, i) => `${shortMonthLabel(m)} ${s.values[i]?.format() ?? ''}`)
      .join(', ');
    return `${label}: ${months}; total ${s.total.format()}`;
  });
  return `${head} ${parts.join('. ')}.`;
};
