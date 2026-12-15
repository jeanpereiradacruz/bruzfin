import { addMonths, type YearMonth } from '../transactions/dates';
import type { Chart, ChartConfig, ChartData, ChartGrouping, ChartPeriod, ChartType } from './chart';

export const CHART_NAME_MAX_LENGTH = 40;
/** Período personalizado: no máximo 24 meses (como na API). */
export const CHART_MAX_MONTHS = 24;

export const CHART_TYPES: readonly ChartType[] = ['BAR', 'LINE', 'DONUT'];
export const CHART_DATA_OPTIONS: readonly ChartData[] = ['OUT', 'IN', 'IN_OUT', 'BALANCE'];
export const CHART_GROUPINGS: readonly ChartGrouping[] = [
  'NONE',
  'CATEGORY',
  'MERCHANT',
  'TAG',
  'ACCOUNT',
];
export const CHART_PERIODS: readonly ChartPeriod[] = [
  'LAST_6_MONTHS',
  'THIS_MONTH',
  'THIS_YEAR',
  'CUSTOM',
];

/** O que está na tela. `from`/`to` ficam guardados mesmo fora do personalizado (voltar não perde a escolha). */
export type ChartFormInput = {
  readonly name: string;
  readonly type: ChartType;
  readonly data: ChartData;
  readonly groupBy: ChartGrouping;
  readonly period: ChartPeriod;
  readonly from: YearMonth;
  readonly to: YearMonth;
};

export type ChartFormErrors = {
  readonly name?: string;
  readonly period?: string;
};

export const emptyChartForm = (current: YearMonth): ChartFormInput => ({
  name: '',
  type: 'DONUT',
  data: 'OUT',
  groupBy: 'CATEGORY',
  period: 'THIS_MONTH',
  from: addMonths(current, -5),
  to: current,
});

export const chartFormOf = (chart: Chart, current: YearMonth): ChartFormInput => ({
  name: chart.name,
  ...chart.config,
  from: chart.config.from ?? addMonths(current, -5),
  to: chart.config.to ?? current,
});

/** Saldo e entradas x saídas são um número por mês: não se dividem em grupos. */
const ungroupedData = (data: ChartData): boolean => data === 'IN_OUT' || data === 'BALANCE';

/**
 * Motivo de uma opção estar indisponível com as outras escolhas (ou null se pode). Mesmas regras da API:
 * saldo só em barras ou linha e sem agrupar; entradas e saídas sem agrupar; rosca precisa de grupos.
 */
export const typeUnavailable = (type: ChartType, form: ChartFormInput): string | null =>
  type === 'DONUT' && form.data === 'BALANCE' ? 'Saldo só aparece em barras ou linha.' : null;

export const dataUnavailable = (data: ChartData, form: ChartFormInput): string | null =>
  data === 'BALANCE' && form.type === 'DONUT' ? 'Saldo só aparece em barras ou linha.' : null;

export const groupingUnavailable = (
  grouping: ChartGrouping,
  form: ChartFormInput,
): string | null => {
  if (grouping !== 'NONE' && ungroupedData(form.data)) {
    return form.data === 'BALANCE'
      ? 'Saldo não se divide em grupos.'
      : 'Entradas e saídas já são os dois grupos.';
  }
  if (grouping === 'NONE' && form.type === 'DONUT' && !ungroupedData(form.data)) {
    return 'A rosca precisa de um agrupamento.';
  }
  return null;
};

/**
 * Aplica uma mudança e acerta o que deixou de combinar, para o formulário nunca ficar num estado que a API
 * recusa: ex.: escolher Saldo tira o agrupamento; escolher Rosca sem agrupamento agrupa por categoria.
 */
export const changeChartForm = (
  form: ChartFormInput,
  patch: Partial<ChartFormInput>,
): ChartFormInput => {
  const next = { ...form, ...patch };
  if (ungroupedData(next.data) && next.groupBy !== 'NONE') return { ...next, groupBy: 'NONE' };
  if (next.type === 'DONUT' && !ungroupedData(next.data) && next.groupBy === 'NONE') {
    return { ...next, groupBy: 'CATEGORY' };
  }
  return next;
};

const monthsBetween = (from: YearMonth, to: YearMonth): number => {
  const index = (m: YearMonth) => Number(m.slice(0, 4)) * 12 + Number(m.slice(5, 7));
  return index(to) - index(from) + 1;
};

/** Erro do período personalizado (ordem dos meses e máximo de 24), ou undefined. */
export const chartPeriodError = (form: ChartFormInput): string | undefined => {
  if (form.period !== 'CUSTOM') return undefined;
  if (form.from > form.to) return 'O mês inicial precisa vir antes do final.';
  if (monthsBetween(form.from, form.to) > CHART_MAX_MONTHS) {
    return `Escolha até ${CHART_MAX_MONTHS} meses.`;
  }
  return undefined;
};

/** Configuração que o formulário descreve (para a prévia), ou null se o período não vale. */
export const chartConfigOf = (form: ChartFormInput): ChartConfig | null =>
  chartPeriodError(form) === undefined &&
  typeUnavailable(form.type, form) === null &&
  groupingUnavailable(form.groupBy, form) === null
    ? {
        type: form.type,
        data: form.data,
        groupBy: form.groupBy,
        period: form.period,
        from: form.period === 'CUSTOM' ? form.from : null,
        to: form.period === 'CUSTOM' ? form.to : null,
      }
    : null;

export type ValidChartForm = { readonly name: string; readonly config: ChartConfig };

/** Valida antes de enviar: nome de 1 a 40 caracteres (espaços repetidos viram um) e período válido. */
export const validateChartForm = (
  form: ChartFormInput,
):
  | { readonly ok: true; readonly value: ValidChartForm }
  | { readonly ok: false; readonly errors: ChartFormErrors } => {
  const name = form.name.trim().replace(/\s+/g, ' ');
  const errors: { name?: string; period?: string } = {};
  if (name.length === 0) errors.name = 'Dê um nome ao gráfico.';
  else if (name.length > CHART_NAME_MAX_LENGTH) {
    errors.name = `Use até ${CHART_NAME_MAX_LENGTH} caracteres.`;
  }
  const period = chartPeriodError(form);
  if (period) errors.period = period;
  const config = chartConfigOf(form);
  if (errors.name || errors.period || !config) return { ok: false, errors };
  return { ok: true, value: { name, config } };
};
