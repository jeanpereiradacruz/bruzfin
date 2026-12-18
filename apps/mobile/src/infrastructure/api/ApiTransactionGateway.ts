import {
  createTransaction,
  deleteTransaction,
  getTransaction,
  listTransactions,
  type TransactionRequest,
  type Transaction as TransactionResponse,
  updateTransaction,
} from '@bruzfin/api-client';
import {
  domainError,
  err,
  Money,
  ok,
  type Result,
  type Transaction,
  type TransactionDraft,
  type TransactionError,
  type TransactionErrorCode,
  type TransactionGateway,
  type TransactionQuery,
} from '@bruzfin/core';

const MESSAGES: Record<TransactionErrorCode, string> = {
  'transaction.not-ready': 'Seu lar ainda está sendo preparado. Tente de novo em instantes.',
  'transaction.not-found':
    'Este lançamento não existe mais. Outro membro do lar pode ter excluído.',
  'transaction.invalid': 'Algum campo não foi aceito. Confira e tente de novo.',
  'transaction.too-many-tags': 'O lar chegou ao limite de 500 tags.',
  'transaction.unavailable': 'Não foi possível falar com o BruzFin. Verifique sua conexão.',
};

/** Mensagens mais específicas para alguns `code` da API (a categoria do erro no app continua a mesma). */
const DETAILED: Record<string, string> = {
  'transaction.account-not-found': 'Esta conta não existe mais ou não está visível para você.',
  'transaction.category-not-found':
    'Esta categoria não existe mais. Outro membro do lar pode ter excluído.',
  'transaction.merchant-not-found':
    'Este estabelecimento não existe mais. Outro membro do lar pode ter excluído.',
  'transaction.category-does-not-match':
    'Use uma categoria de saída numa compra e uma de entrada numa entrada.',
  'transaction.invalid-date': 'Use uma data a partir de 2000 e até um ano à frente.',
};

/** `code` dos Problem Details da API → erro do app. */
const API_CODES: Record<string, TransactionErrorCode> = {
  'transaction.household-not-ready': 'transaction.not-ready',
  'transaction.not-found': 'transaction.not-found',
  'transaction.account-not-found': 'transaction.not-found',
  'transaction.category-not-found': 'transaction.not-found',
  'transaction.merchant-not-found': 'transaction.not-found',
  'transaction.category-does-not-match': 'transaction.invalid',
  'transaction.invalid-amount': 'transaction.invalid',
  'transaction.invalid-description': 'transaction.invalid',
  'transaction.invalid-date': 'transaction.invalid',
  'transaction.invalid-tag': 'transaction.invalid',
  'transaction.too-many-tags': 'transaction.invalid',
  'transaction.invalid-month': 'transaction.invalid',
  'transaction.too-many-household-tags': 'transaction.too-many-tags',
};

const failure = (
  code: TransactionErrorCode,
  message = MESSAGES[code],
): Result<never, TransactionError> => err(domainError(code, message));

type ApiResult = { readonly status: number; readonly data: unknown };

const toError = (response: ApiResult): Result<never, TransactionError> => {
  const apiCode =
    typeof response.data === 'object' && response.data !== null && 'code' in response.data
      ? String((response.data as { code: unknown }).code)
      : '';
  // 400 de validação (Bean Validation) não tem `code`: o formulário já valida antes.
  if (apiCode === '' && response.status === 400) return failure('transaction.invalid');
  const code = API_CODES[apiCode];
  return code
    ? failure(code, DETAILED[apiCode] ?? MESSAGES[code])
    : failure('transaction.unavailable');
};

export const toTransaction = (dto: TransactionResponse): Transaction => {
  const amount = Money.fromDecimalString(dto.amount);
  if (!amount.ok) throw new Error('Valor inválido na resposta da API');
  return {
    id: dto.id,
    accountId: dto.accountId,
    direction: dto.direction,
    amount: amount.value,
    description: dto.description,
    // A API manda `null` quando não há estabelecimento cadastrado.
    merchantId: dto.merchantId ?? null,
    categoryId: dto.categoryId,
    date: dto.date,
    tags: dto.tags,
    createdByMe: dto.createdByMe,
    shared: dto.shared,
  };
};

export const toTransactionRequest = (draft: TransactionDraft): TransactionRequest => ({
  accountId: draft.accountId,
  direction: draft.direction,
  amount: draft.amount.toDecimalString(),
  description: draft.description,
  ...(draft.merchantId ? { merchantId: draft.merchantId } : {}),
  categoryId: draft.categoryId,
  date: draft.date,
  tags: [...draft.tags],
});

const call = async <T>(
  request: () => Promise<ApiResult>,
  successStatus: number,
  convert: (data: never) => T,
): Promise<Result<T, TransactionError>> => {
  try {
    const response = await request();
    return response.status === successStatus
      ? ok(convert(response.data as never))
      : toError(response);
  } catch {
    return failure('transaction.unavailable');
  }
};

/** Adapter do `TransactionGateway` sobre o cliente gerado pelo orval. */
export class ApiTransactionGateway implements TransactionGateway {
  list(query: TransactionQuery) {
    return call(
      () =>
        listTransactions({
          month: query.month,
          ...(query.accountId ? { accountId: query.accountId } : {}),
          ...(query.direction ? { direction: query.direction } : {}),
        }),
      200,
      (data: readonly TransactionResponse[]) => data.map(toTransaction),
    );
  }

  get(id: string) {
    return call(() => getTransaction(id), 200, toTransaction);
  }

  create(draft: TransactionDraft) {
    return call(() => createTransaction(toTransactionRequest(draft)), 201, toTransaction);
  }

  update(id: string, draft: TransactionDraft) {
    return call(() => updateTransaction(id, toTransactionRequest(draft)), 200, toTransaction);
  }

  remove(id: string) {
    return call(
      () => deleteTransaction(id),
      204,
      () => undefined,
    );
  }
}
