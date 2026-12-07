import {
  type Account as AccountDto,
  type AccountRequest,
  createAccount,
  deleteAccount,
  listAccounts,
  updateAccount,
} from '@bruzfin/api-client';
import {
  type Account,
  type AccountDraft,
  type AccountError,
  type AccountErrorCode,
  type AccountGateway,
  domainError,
  err,
  Money,
  ok,
  type Result,
} from '@bruzfin/core';

const MESSAGES: Record<AccountErrorCode, string> = {
  'account.not-ready': 'Seu lar ainda está sendo preparado. Tente de novo em instantes.',
  'account.not-found': 'Esta conta não existe mais ou não está visível para você.',
  'account.invalid': 'Algum campo não foi aceito. Confira e tente de novo.',
  'account.invalid-payment-account':
    'Escolha outra conta para pagar a fatura: cartão compartilhado precisa de conta compartilhada.',
  'account.visibility-owner-only': 'Só quem criou a conta pode mudar a visibilidade.',
  'account.pays-a-card':
    'Esta conta paga a fatura de um cartão. Troque a conta do cartão antes de excluir.',
  'account.pays-someone-elses-card':
    'Esta conta paga a fatura de um cartão de outra pessoa ou compartilhado, então precisa continuar compartilhada.',
  'account.type-change-not-allowed': 'Uma conta não pode virar cartão, nem um cartão virar conta.',
  'account.too-many-accounts': 'Você chegou ao limite de 50 contas e cartões.',
  'account.unavailable': 'Não foi possível falar com o BruzFin. Verifique sua conexão.',
};

/** `code` dos Problem Details da API → erro do app. */
const API_CODES: Record<string, AccountErrorCode> = {
  'account.household-not-ready': 'account.not-ready',
  'account.not-found': 'account.not-found',
  'account.invalid-name': 'account.invalid',
  'account.invalid-amount': 'account.invalid',
  'account.invalid-limit': 'account.invalid',
  'account.invalid-day': 'account.invalid',
  'account.balance-required': 'account.invalid',
  'account.card-terms-required': 'account.invalid',
  'account.invalid-payment-account': 'account.invalid-payment-account',
  'account.payment-account-not-shared': 'account.invalid-payment-account',
  'account.visibility-owner-only': 'account.visibility-owner-only',
  'account.pays-a-card': 'account.pays-a-card',
  'account.pays-someone-elses-card': 'account.pays-someone-elses-card',
  'account.type-change-not-allowed': 'account.type-change-not-allowed',
  'account.too-many-accounts': 'account.too-many-accounts',
};

const failure = (code: AccountErrorCode): Result<never, AccountError> =>
  err(domainError(code, MESSAGES[code]));

type ApiResult = { readonly status: number; readonly data: unknown };

const toError = (response: ApiResult): Result<never, AccountError> => {
  const apiCode =
    typeof response.data === 'object' && response.data !== null && 'code' in response.data
      ? String((response.data as { code: unknown }).code)
      : '';
  // 400 de validação (Bean Validation) não tem `code`: o formulário já valida antes.
  if (apiCode === '' && response.status === 400) return failure('account.invalid');
  return failure(API_CODES[apiCode] ?? 'account.unavailable');
};

/** Valor decimal da API ("1234.56") em centavos, sem float. Campo ausente ou `null` vira `null`. */
const money = (value: string | null | undefined): Money | null => {
  if (value === undefined || value === null) return null;
  const parsed = Money.fromDecimalString(value);
  if (!parsed.ok) throw new Error('Valor inválido na resposta da API');
  return parsed.value;
};

/**
 * A API manda `null` nos campos que não valem para o tipo (ex.: `creditLimit` numa conta corrente);
 * o tipo gerado pelo orval só prevê o campo ausente, então os dois casos são tratados.
 */
export const toAccount = (dto: AccountDto): Account => {
  const creditLimit = money(dto.creditLimit);
  return {
    id: dto.id,
    type: dto.type,
    name: dto.name,
    visibility: dto.visibility,
    ownedByMe: dto.ownedByMe,
    includeInTotal: dto.includeInTotal,
    balance: dto.type === 'CREDIT_CARD' ? null : (money(dto.currentBalance) ?? Money.zero()),
    card:
      dto.type === 'CREDIT_CARD' &&
      creditLimit &&
      dto.closingDay != null &&
      dto.dueDay != null &&
      dto.paymentAccountId != null
        ? {
            creditLimit,
            closingDay: dto.closingDay,
            dueDay: dto.dueDay,
            paymentAccountId: dto.paymentAccountId,
          }
        : null,
  };
};

export const toRequest = (draft: AccountDraft): AccountRequest => ({
  type: draft.type,
  name: draft.name,
  visibility: draft.visibility,
  includeInTotal: draft.includeInTotal,
  ...(draft.balance ? { currentBalance: draft.balance.toDecimalString() } : {}),
  ...(draft.card
    ? {
        creditLimit: draft.card.creditLimit.toDecimalString(),
        closingDay: draft.card.closingDay,
        dueDay: draft.card.dueDay,
        paymentAccountId: draft.card.paymentAccountId,
      }
    : {}),
});

const call = async <T>(
  request: () => Promise<ApiResult>,
  successStatus: number,
  convert: (data: never) => T,
): Promise<Result<T, AccountError>> => {
  try {
    const response = await request();
    return response.status === successStatus
      ? ok(convert(response.data as never))
      : toError(response);
  } catch {
    return failure('account.unavailable');
  }
};

/** Adapter do `AccountGateway` sobre o cliente gerado pelo orval (`/api/v1/accounts`). */
export class ApiAccountGateway implements AccountGateway {
  list(): Promise<Result<readonly Account[], AccountError>> {
    return call(
      () => listAccounts(),
      200,
      (data: readonly AccountDto[]) => data.map(toAccount),
    );
  }

  create(draft: AccountDraft): Promise<Result<Account, AccountError>> {
    return call(() => createAccount(toRequest(draft)), 201, toAccount);
  }

  update(id: string, draft: AccountDraft): Promise<Result<Account, AccountError>> {
    return call(() => updateAccount(id, toRequest(draft)), 200, toAccount);
  }

  remove(id: string): Promise<Result<void, AccountError>> {
    return call(
      () => deleteAccount(id),
      204,
      () => undefined,
    );
  }
}
