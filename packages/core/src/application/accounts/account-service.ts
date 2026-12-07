import type { Account } from '../../domain/accounts/account';
import {
  type AccountFormErrors,
  type AccountFormInput,
  validateAccountForm,
} from '../../domain/accounts/account-form';
import type { DomainError } from '../../shared/domain-error';
import { err, type Result } from '../../shared/result';
import type { AccountError, AccountGateway } from './ports';

/** Formulário com campos inválidos: nada foi enviado. */
export type AccountFormError = DomainError<'account.invalid-form'> & {
  readonly fields: AccountFormErrors;
};

export type AccountSaveError = AccountError | AccountFormError;

/** Casos de uso de contas e cartões no app: listar, salvar (criar ou editar) e excluir. */
export class AccountService {
  constructor(private readonly gateway: AccountGateway) {}

  list(): Promise<Result<readonly Account[], AccountError>> {
    return this.gateway.list();
  }

  /** Cria (sem `id`) ou altera. Valida antes de ir à rede. */
  async save(input: AccountFormInput, id?: string): Promise<Result<Account, AccountSaveError>> {
    const draft = validateAccountForm(input);
    if (!draft.ok) {
      return err({
        code: 'account.invalid-form',
        message: 'Confira os campos destacados.',
        fields: draft.error,
      });
    }
    return id === undefined
      ? this.gateway.create(draft.value)
      : this.gateway.update(id, draft.value);
  }

  remove(id: string): Promise<Result<void, AccountError>> {
    return this.gateway.remove(id);
  }
}
