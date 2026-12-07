import type { Category } from '../../domain/catalog/catalog';
import type { Transaction } from '../../domain/transactions/transaction';
import {
  type TransactionFormErrors,
  type TransactionFormInput,
  validateTransactionForm,
} from '../../domain/transactions/transaction-form';
import type { DomainError } from '../../shared/domain-error';
import { err, type Result } from '../../shared/result';
import type { TransactionError, TransactionGateway, TransactionQuery } from './ports';

/** Formulário com campos inválidos: nada foi enviado. */
export type TransactionFormError = DomainError<'transaction.invalid-form'> & {
  readonly fields: TransactionFormErrors;
};

export type TransactionSaveError = TransactionError | TransactionFormError;

/** Casos de uso dos lançamentos no app. O formulário é validado antes de ir à rede. */
export class TransactionService {
  constructor(
    private readonly gateway: TransactionGateway,
    private readonly today: () => string,
  ) {}

  list(query: TransactionQuery): Promise<Result<readonly Transaction[], TransactionError>> {
    return this.gateway.list(query);
  }

  get(id: string): Promise<Result<Transaction, TransactionError>> {
    return this.gateway.get(id);
  }

  async save(
    input: TransactionFormInput,
    categories: readonly Category[],
    id?: string,
  ): Promise<Result<Transaction, TransactionSaveError>> {
    const draft = validateTransactionForm(input, categories, this.today());
    if (!draft.ok) {
      return err({
        code: 'transaction.invalid-form',
        message: 'Confira os campos destacados.',
        fields: draft.error,
      });
    }
    return id === undefined
      ? this.gateway.create(draft.value)
      : this.gateway.update(id, draft.value);
  }

  remove(id: string): Promise<Result<void, TransactionError>> {
    return this.gateway.remove(id);
  }
}
