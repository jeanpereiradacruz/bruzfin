import type { Category, CategoryKind, Merchant } from '../catalog/catalog';
import type { Money } from '../money/money';

/** Saída (compra, pagamento) ou entrada (salário, reembolso). O valor é sempre positivo. */
export type Direction = 'OUT' | 'IN';

export const DIRECTION_LABELS: Record<Direction, string> = {
  OUT: '▼ Saída',
  IN: '▲ Entrada',
};

export const TRANSACTION_DESCRIPTION_MAX_LENGTH = 60;
export const TRANSACTION_MAX_TAGS = 10;

export type Transaction = {
  readonly id: string;
  readonly accountId: string;
  readonly direction: Direction;
  /** Sempre positivo; a direção dá o sinal. */
  readonly amount: Money;
  /** Estabelecimento (compra) ou origem (entrada). */
  readonly description: string;
  readonly merchantId: string | null;
  readonly categoryId: string;
  /** Data do lançamento, `AAAA-MM-DD`. */
  readonly date: string;
  readonly tags: readonly string[];
  readonly createdByMe: boolean;
  /** A conta é compartilhada com o lar (filtro Lar); se não, é privada do usuário (Só eu). */
  readonly shared: boolean;
};

/** Tipos de categoria aceitos em cada direção: transferência/fatura serve para as duas. */
const KINDS_BY_DIRECTION: Record<Direction, readonly CategoryKind[]> = {
  OUT: ['EXPENSE', 'TRANSFER'],
  IN: ['INCOME', 'TRANSFER'],
};

export const categoryFitsDirection = (category: Category, direction: Direction): boolean =>
  KINDS_BY_DIRECTION[direction].includes(category.kind);

/** Categorias que podem ser escolhidas na direção, com as do tipo principal primeiro. */
export const categoriesFor = (
  categories: readonly Category[],
  direction: Direction,
): readonly Category[] => {
  const order = KINDS_BY_DIRECTION[direction];
  return categories
    .filter((c) => order.includes(c.kind))
    .sort((a, b) => order.indexOf(a.kind) - order.indexOf(b.kind));
};

/** Valor com sinal, como na lista: "− R$ 214,37" ou "+ R$ 8.500,00" (sinal tipográfico, nunca só cor). */
export const signedAmount = (transaction: Pick<Transaction, 'direction' | 'amount'>): string =>
  `${transaction.direction === 'IN' ? '+' : '−'} ${transaction.amount.format({ sign: 'never' })}`;

const fold = (text: string): string =>
  text
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toLowerCase()
    .trim();

/**
 * Estabelecimentos cadastrados que combinam com o que foi digitado (sem acentos e sem diferenciar maiúsculas),
 * primeiro os que começam com o texto. Vazio sem texto ou quando o texto já é o nome exato.
 */
export const suggestMerchants = (
  merchants: readonly Merchant[],
  typed: string,
  limit = 5,
): readonly Merchant[] => {
  const query = fold(typed);
  if (query.length === 0) return [];
  const matches = merchants.filter((m) => {
    const name = fold(m.name);
    return name !== query && (name.includes(query) || fold(m.statementName ?? '').includes(query));
  });
  const starts = matches.filter((m) => fold(m.name).startsWith(query));
  const rest = matches.filter((m) => !fold(m.name).startsWith(query));
  return [...starts, ...rest].slice(0, limit);
};
