import {
  type ChartData as ChartDataDto,
  type Chart as ChartDto,
  type ChartRequest,
  createChart,
  deleteChart,
  type GetChartDataParams,
  getChartData,
  listCharts,
  updateChart,
} from '@bruzfin/api-client';
import {
  type Chart,
  type ChartConfig,
  type ChartError,
  type ChartGateway,
  type ChartResult,
  domainError,
  err,
  Money,
  ok,
  type Result,
  type SummaryScope,
} from '@bruzfin/core';

const NOT_READY = 'Seu lar ainda está sendo preparado. Tente de novo em instantes.';
const UNAVAILABLE = 'Não foi possível falar com o BruzFin. Verifique sua conexão.';

const money = (value: string): Money => {
  const parsed = Money.fromDecimalString(value);
  if (!parsed.ok) throw new Error('Valor inválido na resposta da API');
  return parsed.value;
};

export const toChart = (dto: ChartDto): Chart => ({
  id: dto.id,
  name: dto.name,
  config: {
    type: dto.type,
    data: dto.data,
    groupBy: dto.groupBy,
    period: dto.period,
    from: dto.from ?? null,
    to: dto.to ?? null,
  },
});

export const toChartResult = (dto: ChartDataDto): ChartResult => ({
  months: dto.months,
  series: dto.series.map((s) => ({
    key: s.key,
    label: s.label,
    kind: s.kind,
    values: s.values.map(money),
    total: money(s.total),
  })),
});

/** Parâmetros da consulta: `from`/`to` só no personalizado (a URL é a chave do cache offline). */
export const chartParams = (config: ChartConfig, scope: SummaryScope): GetChartDataParams => ({
  type: config.type,
  data: config.data,
  groupBy: config.groupBy,
  period: config.period,
  ...(config.period === 'CUSTOM' && config.from ? { from: config.from } : {}),
  ...(config.period === 'CUSTOM' && config.to ? { to: config.to } : {}),
  scope,
});

const INVALID = new Set([
  'insights.invalid-chart-name',
  'insights.chart-balance-grouped',
  'insights.chart-in-out-grouped',
  'insights.chart-donut-ungrouped',
  'insights.invalid-chart-period',
]);

const failure = (data: unknown): ChartError => {
  const code =
    typeof data === 'object' && data !== null && 'code' in data
      ? String((data as { code: unknown }).code)
      : '';
  if (code === 'insights.household-not-ready') return domainError('chart.not-ready', NOT_READY);
  if (code === 'insights.chart-not-found') {
    return domainError('chart.not-found', 'Este gráfico não existe mais.');
  }
  if (code === 'insights.chart-limit-reached') {
    return domainError(
      'chart.limit-reached',
      'Você já tem 20 gráficos. Exclua um para criar outro.',
    );
  }
  if (INVALID.has(code)) {
    return domainError(
      'chart.invalid',
      'Essa combinação de opções não é aceita. Confira e tente de novo.',
    );
  }
  return domainError('chart.unavailable', UNAVAILABLE);
};

const request = (name: string, config: ChartConfig): ChartRequest => ({
  name,
  type: config.type,
  data: config.data,
  groupBy: config.groupBy,
  period: config.period,
  ...(config.from ? { from: config.from } : {}),
  ...(config.to ? { to: config.to } : {}),
});

/** Adapter do `ChartGateway` sobre o cliente gerado pelo orval. */
export class ApiChartGateway implements ChartGateway {
  async list(): Promise<Result<readonly Chart[], ChartError>> {
    try {
      const response = await listCharts();
      if (response.status === 200) return ok((response.data as ChartDto[]).map(toChart));
      return err(failure(response.data));
    } catch {
      return err(domainError('chart.unavailable', UNAVAILABLE));
    }
  }

  async data(config: ChartConfig, scope: SummaryScope): Promise<Result<ChartResult, ChartError>> {
    try {
      const response = await getChartData(chartParams(config, scope));
      if (response.status === 200) return ok(toChartResult(response.data as ChartDataDto));
      return err(failure(response.data));
    } catch {
      return err(domainError('chart.unavailable', UNAVAILABLE));
    }
  }

  async create(name: string, config: ChartConfig): Promise<Result<Chart, ChartError>> {
    try {
      const response = await createChart(request(name, config));
      if (response.status === 201) return ok(toChart(response.data as ChartDto));
      return err(failure(response.data));
    } catch {
      return err(domainError('chart.unavailable', UNAVAILABLE));
    }
  }

  async update(id: string, name: string, config: ChartConfig): Promise<Result<Chart, ChartError>> {
    try {
      const response = await updateChart(id, request(name, config));
      if (response.status === 200) return ok(toChart(response.data as ChartDto));
      return err(failure(response.data));
    } catch {
      return err(domainError('chart.unavailable', UNAVAILABLE));
    }
  }

  async remove(id: string): Promise<Result<void, ChartError>> {
    try {
      const response = await deleteChart(id);
      if (response.status === 204) return ok(undefined);
      return err(failure(response.data));
    } catch {
      return err(domainError('chart.unavailable', UNAVAILABLE));
    }
  }
}
