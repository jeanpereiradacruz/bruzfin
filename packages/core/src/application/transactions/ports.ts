import type { YearMonth } from '../../domain/transactions/dates';
import type { Direction, Transaction } from '../../domain/transactions/transaction';
import type { TransactionDraft } from '../../domain/transactions/transaction-form';
import type { DomainError } from '../../shared/domain-error';
import type { Result } from '../../shared/result';

export type TransactionErrorCode =
  /** O lar automático ainda está sendo criado. */
  | 'transaction.not-ready'
  /** O lançamento (ou a conta, categoria, estabelecimento) não existe mais ou não está visível. */
  | 'transaction.not-found'
  /** Algum campo foi recusado pela API (o formulário já valida antes). */
  | 'transaction.invalid'
  | 'transaction.too-many-tags'
  /** Sem internet, API fora do ar ou resposta inesperada. */
  | 'transaction.unavailable';
export type TransactionError = DomainError<TransactionErrorCode>;

export type TransactionQuery = {
  readonly month: YearMonth;
  readonly accountId?: string;
  readonly direction?: Direction;
};

/** Porta para a API de lançamentos (`/api/v1/transactions`). */
export interface TransactionGateway {
  list(query: TransactionQuery): Promise<Result<readonly Transaction[], TransactionError>>;
  get(id: string): Promise<Result<Transaction, TransactionError>>;
  create(draft: TransactionDraft): Promise<Result<Transaction, TransactionError>>;
  update(id: string, draft: TransactionDraft): Promise<Result<Transaction, TransactionError>>;
  remove(id: string): Promise<Result<void, TransactionError>>;
}
