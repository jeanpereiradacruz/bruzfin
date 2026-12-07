import type { Money } from '../money/money';

/**
 * Tipo da categoria. `TRANSFER` ("Não conta nos gastos") é para transferência entre contas e pagamento de
 * fatura: fica fora de entradas, saídas e gráficos, para a fatura do cartão não ser contada duas vezes.
 */
export type CategoryKind = 'EXPENSE' | 'INCOME' | 'TRANSFER';

export const CATEGORY_KINDS: readonly CategoryKind[] = ['EXPENSE', 'INCOME', 'TRANSFER'];

export const CATEGORY_KIND_LABELS: Readonly<Record<CategoryKind, string>> = {
  EXPENSE: '▼ Saídas',
  INCOME: '▲ Entradas',
  TRANSFER: 'Não conta nos gastos',
};

export type CategoryIcon =
  | 'HOME'
  | 'FOOD'
  | 'CAR'
  | 'HEALTH'
  | 'FUN'
  | 'SHIRT'
  | 'BOOK'
  | 'GRAD'
  | 'GIFT'
  | 'PLANE'
  | 'WALLET'
  | 'BOLT'
  | 'SWAP'
  | 'OTHER';

/** Ícones na ordem da grade do formulário, com o nome lido pelo leitor de tela. */
export const CATEGORY_ICON_LABELS: Readonly<Record<CategoryIcon, string>> = {
  HOME: 'casa',
  FOOD: 'talheres',
  CAR: 'carro',
  HEALTH: 'coração',
  FUN: 'estrela',
  SHIRT: 'camiseta',
  BOOK: 'livro',
  GRAD: 'capelo',
  GIFT: 'presente',
  PLANE: 'avião',
  WALLET: 'carteira',
  BOLT: 'raio',
  SWAP: 'setas de transferência',
  OTHER: 'outros',
};

export const CATEGORY_ICONS = Object.keys(CATEGORY_ICON_LABELS) as readonly CategoryIcon[];

export const CATEGORY_NAME_MAX_LENGTH = 40;
export const MERCHANT_NAME_MAX_LENGTH = 60;
export const TAG_NAME_MAX_LENGTH = 30;
export const MERCHANT_MAX_TAGS = 10;

export type Category = {
  readonly id: string;
  readonly name: string;
  readonly kind: CategoryKind;
  readonly icon: CategoryIcon;
  /** Só em categorias de saída. */
  readonly monthlyLimit: Money | null;
  readonly merchantCount: number;
};

export type Merchant = {
  readonly id: string;
  readonly name: string;
  /** Como aparece no extrato do banco (para reconhecer na importação). */
  readonly statementName: string | null;
  readonly categoryId: string;
  /** Nomes das tags, sem `#`, em ordem alfabética. */
  readonly tags: readonly string[];
};

export type Tag = {
  readonly id: string;
  readonly name: string;
  /** Quantos estabelecimentos (e, na fase 6, lançamentos) usam a tag. */
  readonly usage: number;
};

/**
 * Nome de tag como a API guarda: minúsculas sem acento, números e hífens ("#Compras do Mês" → "compras-do-mes").
 * Devolve `null` quando não sobra um nome válido.
 */
export const normalizeTagName = (typed: string): string | null => {
  const text = typed
    .trim()
    .replace(/^#+\s*/, '')
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toLowerCase()
    .replace(/[\s_]+/g, '-')
    .replace(/-{2,}/g, '-');
  return text.length > 0 &&
    text.length <= TAG_NAME_MAX_LENGTH &&
    /^[a-z0-9]+(-[a-z0-9]+)*$/.test(text)
    ? text
    : null;
};

/** Categorias que podem receber os estabelecimentos e lançamentos de `category` quando ela for excluída. */
export const replacementOptions = (
  categories: readonly Category[],
  category: Category,
): readonly Category[] =>
  categories.filter((c) => c.kind === category.kind && c.id !== category.id);

/** Texto de apoio da linha da categoria ("3 estabelecimentos"). */
export const merchantCountLabel = (count: number): string =>
  count === 0
    ? 'Nenhum estabelecimento'
    : count === 1
      ? '1 estabelecimento'
      : `${count} estabelecimentos`;

/** Texto de apoio da linha da tag ("14 usos"). */
export const tagUsageLabel = (usage: number): string =>
  usage === 0 ? 'Nenhum uso ainda' : usage === 1 ? '1 uso' : `${usage} usos`;
