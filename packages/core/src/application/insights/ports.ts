import type { Chart, ChartConfig, ChartResult } from '../../domain/insights/chart';
import type { MonthSummary, SummaryScope } from '../../domain/insights/summary';
import type { YearMonth } from '../../domain/transactions/dates';
import type { DomainError } from '../../shared/domain-error';
import type { Result } from '../../shared/result';

export type SummaryErrorCode =
  /** O lar automático ainda está sendo criado. */
  | 'summary.not-ready'
  /** Sem internet, API fora do ar ou resposta inesperada. */
  | 'summary.unavailable';
export type SummaryError = DomainError<SummaryErrorCode>;

/** Porta para a API de resumo (`/api/v1/summary`). */
export interface SummaryGateway {
  summary(month: YearMonth, scope: SummaryScope): Promise<Result<MonthSummary, SummaryError>>;
}

export type ChartErrorCode =
  /** O lar automático ainda está sendo criado. */
  | 'chart.not-ready'
  /** Sem internet, API fora do ar ou resposta inesperada. */
  | 'chart.unavailable';
export type ChartError = DomainError<ChartErrorCode>;

/** Porta para a API de gráficos (`/api/v1/charts`). */
export interface ChartGateway {
  /** Gráficos do usuário na ordem dele (na primeira vez a API cria os dois padrão). */
  list(): Promise<Result<readonly Chart[], ChartError>>;
  /** Números de uma configuração, com o filtro Lar · Só eu. */
  data(config: ChartConfig, scope: SummaryScope): Promise<Result<ChartResult, ChartError>>;
}
