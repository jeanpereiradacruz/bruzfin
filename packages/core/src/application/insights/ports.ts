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
