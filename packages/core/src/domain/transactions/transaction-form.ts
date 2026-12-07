import { err, ok, type Result } from '../../shared/result';
import type { Category, Merchant } from '../catalog/catalog';
import { normalizeTagName } from '../catalog/catalog';
import { Money } from '../money/money';
import { addDays, isValidIsoDate } from './dates';
import {
  categoryFitsDirection,
  type Direction,
  TRANSACTION_DESCRIPTION_MAX_LENGTH,
  TRANSACTION_MAX_TAGS,
  type Transaction,
} from './transaction';

const LIMIT_CENTS = 100_000_000_000_000;
const EARLIEST = '2000-01-01';

export type TransactionFormInput = {
  readonly direction: Direction;
  /** Valor em texto pt-BR ("214,37"), sempre positivo. */
  readonly amount: string;
  readonly description: string;
  /** Estabelecimento cadastrado escolhido nas sugestões; some se a pessoa editar o nome. */
  readonly merchantId: string | null;
  readonly categoryId: string | null;
  readonly accountId: string | null;
  /** `AAAA-MM-DD`. */
  readonly date: string;
  readonly tags: readonly string[];
};

export type TransactionDraft = {
  readonly accountId: string;
  readonly direction: Direction;
  readonly amount: Money;
  readonly description: string;
  readonly merchantId: string | null;
  readonly categoryId: string;
  readonly date: string;
  readonly tags: readonly string[];
};

export type TransactionFormErrors = Partial<
  Record<'amount' | 'description' | 'categoryId' | 'accountId' | 'date' | 'tags', string>
>;

export const emptyTransactionForm = (
  today: string,
  direction: Direction = 'OUT',
  accountId: string | null = null,
): TransactionFormInput => ({
  direction,
  amount: '',
  description: '',
  merchantId: null,
  categoryId: null,
  accountId,
  date: today,
  tags: [],
});

export const transactionFormOf = (t: Transaction): TransactionFormInput => ({
  direction: t.direction,
  amount: t.amount.format({ sign: 'never', symbol: false }),
  description: t.description,
  merchantId: t.merchantId,
  categoryId: t.categoryId,
  accountId: t.accountId,
  date: t.date,
  tags: t.tags,
});

/**
 * Escolher um estabelecimento cadastrado preenche o nome, a categoria (se servir para a direção) e as tags padrão
 * dele. As tags continuam editáveis.
 */
export const applyMerchant = (
  input: TransactionFormInput,
  merchant: Merchant,
  categories: readonly Category[],
): TransactionFormInput => {
  const category = categories.find((c) => c.id === merchant.categoryId);
  return {
    ...input,
    description: merchant.name,
    merchantId: merchant.id,
    categoryId:
      category && categoryFitsDirection(category, input.direction) ? category.id : input.categoryId,
    tags: [...merchant.tags],
  };
};

/** Trocar a direção mantém a categoria só se ela servir para a nova direção. */
export const changeDirection = (
  input: TransactionFormInput,
  direction: Direction,
  categories: readonly Category[],
): TransactionFormInput => {
  const category = categories.find((c) => c.id === input.categoryId);
  return {
    ...input,
    direction,
    categoryId: category && categoryFitsDirection(category, direction) ? category.id : null,
  };
};

/** Adiciona uma tag digitada (normalizada); devolve a mensagem de erro se não servir. */
export const addTag = (
  input: TransactionFormInput,
  typed: string,
): Result<TransactionFormInput, string> => {
  const name = normalizeTagName(typed);
  if (name === null) return err('Use até 30 letras sem acento, números e hífens.');
  if (input.tags.includes(name)) return ok(input);
  if (input.tags.length >= TRANSACTION_MAX_TAGS) {
    return err(`Use no máximo ${TRANSACTION_MAX_TAGS} tags.`);
  }
  return ok({ ...input, tags: [...input.tags, name] });
};

export const validateTransactionForm = (
  input: TransactionFormInput,
  categories: readonly Category[],
  today: string,
): Result<TransactionDraft, TransactionFormErrors> => {
  const errors: TransactionFormErrors = {};

  let amount: Money | null = null;
  const parsed = Money.parse(input.amount);
  if (input.amount.trim() === '') errors.amount = 'Informe o valor.';
  else if (!parsed.ok) errors.amount = parsed.error.message;
  else if (!parsed.value.isPositive()) errors.amount = 'O valor precisa ser maior que zero.';
  else if (parsed.value.cents >= LIMIT_CENTS) errors.amount = 'Valor fora do limite permitido.';
  else amount = parsed.value;

  const description = input.description.trim().replace(/\s+/g, ' ');
  if (description.length === 0) {
    errors.description =
      input.direction === 'OUT' ? 'Informe o estabelecimento.' : 'Informe a origem.';
  } else if (description.length > TRANSACTION_DESCRIPTION_MAX_LENGTH) {
    errors.description = `Use no máximo ${TRANSACTION_DESCRIPTION_MAX_LENGTH} caracteres.`;
  }

  const category = categories.find((c) => c.id === input.categoryId);
  if (!category) errors.categoryId = 'Escolha a categoria.';
  else if (!categoryFitsDirection(category, input.direction)) {
    errors.categoryId =
      input.direction === 'OUT'
        ? 'Escolha uma categoria de saída.'
        : 'Escolha uma categoria de entrada.';
  }

  if (!input.accountId) errors.accountId = 'Escolha a conta.';

  if (!isValidIsoDate(input.date)) errors.date = 'Data inválida. Use o formato 02/11/2026.';
  else if (input.date < EARLIEST || input.date > addDays(today, 366)) {
    errors.date = 'Use uma data a partir de 2000 e até um ano à frente.';
  }

  const tags = [...new Set(input.tags)];
  if (tags.length > TRANSACTION_MAX_TAGS) {
    errors.tags = `Use no máximo ${TRANSACTION_MAX_TAGS} tags.`;
  }

  if (Object.keys(errors).length > 0 || !amount || !category || !input.accountId) {
    return err(errors);
  }
  return ok({
    accountId: input.accountId,
    direction: input.direction,
    amount,
    description,
    merchantId: input.merchantId,
    categoryId: category.id,
    date: input.date,
    tags,
  });
};
