import type { Account } from '../../domain/accounts/account';
import type { AccountDraft } from '../../domain/accounts/account-form';
import type { DomainError } from '../../shared/domain-error';
import type { Result } from '../../shared/result';

export type AccountErrorCode =
  /** O lar automático ainda está sendo criado. */
  | 'account.not-ready'
  /** Não existe mais ou é "Só minha" de outra pessoa. */
  | 'account.not-found'
  /** Algum campo foi recusado pela API (o formulário já valida antes). */
  | 'account.invalid'
  /** Conta escolhida para pagar a fatura não serve (cartão, invisível ou privada num cartão compartilhado). */
  | 'account.invalid-payment-account'
  | 'account.visibility-owner-only'
  /** Excluir conta que paga a fatura de um cartão. */
  | 'account.pays-a-card'
  /** Tornar privada uma conta que paga o cartão de outra pessoa ou compartilhado. */
  | 'account.pays-someone-elses-card'
  | 'account.type-change-not-allowed'
  | 'account.too-many-accounts'
  /** Sem internet, API fora do ar ou resposta inesperada. */
  | 'account.unavailable';
export type AccountError = DomainError<AccountErrorCode>;

/** Porta para a API de contas (`/api/v1/accounts`). */
export interface AccountGateway {
  list(): Promise<Result<readonly Account[], AccountError>>;
  create(draft: AccountDraft): Promise<Result<Account, AccountError>>;
  update(id: string, draft: AccountDraft): Promise<Result<Account, AccountError>>;
  remove(id: string): Promise<Result<void, AccountError>>;
}
