import { err, ok, type Result } from '../../shared/result';
import { Money } from '../money/money';
import {
  CATEGORY_NAME_MAX_LENGTH,
  type Category,
  type CategoryIcon,
  type CategoryKind,
  MERCHANT_MAX_TAGS,
  MERCHANT_NAME_MAX_LENGTH,
  type Merchant,
  normalizeTagName,
} from './catalog';

const LIMIT_CENTS = 100_000_000_000_000;

const cleanName = (raw: string): string => raw.trim().replace(/\s+/g, ' ');

const checkName = (name: string, max: number, empty: string): string | undefined => {
  if (name.length === 0) return empty;
  if (name.length > max) return `Use no máximo ${max} caracteres.`;
  return undefined;
};

/* ---------- Categoria ---------- */

export type CategoryFormInput = {
  readonly name: string;
  readonly kind: CategoryKind;
  readonly icon: CategoryIcon;
  /** Limite mensal em texto pt-BR ("1.200,00"); vazio = sem limite. Só vale para Saídas. */
  readonly limit: string;
};

export type CategoryDraft = {
  readonly name: string;
  readonly kind: CategoryKind;
  readonly icon: CategoryIcon;
  readonly monthlyLimit: Money | null;
};

export type CategoryFormErrors = Partial<Record<'name' | 'limit', string>>;

export const emptyCategoryForm = (): CategoryFormInput => ({
  name: '',
  kind: 'EXPENSE',
  icon: 'OTHER',
  limit: '',
});

export const categoryFormOf = (category: Category): CategoryFormInput => ({
  name: category.name,
  kind: category.kind,
  icon: category.icon,
  limit: category.monthlyLimit
    ? category.monthlyLimit.format({ sign: 'never', symbol: false })
    : '',
});

export const validateCategoryForm = (
  input: CategoryFormInput,
): Result<CategoryDraft, CategoryFormErrors> => {
  const errors: CategoryFormErrors = {};
  const name = cleanName(input.name);
  const nameError = checkName(name, CATEGORY_NAME_MAX_LENGTH, 'Dê um nome para a categoria.');
  if (nameError) errors.name = nameError;

  let monthlyLimit: Money | null = null;
  // O limite só existe em Saídas: nos outros tipos, o que foi digitado é ignorado.
  if (input.kind === 'EXPENSE' && input.limit.trim() !== '') {
    const parsed = Money.parse(input.limit);
    if (!parsed.ok) errors.limit = parsed.error.message;
    else if (!parsed.value.isPositive()) errors.limit = 'O limite precisa ser maior que zero.';
    else if (parsed.value.cents >= LIMIT_CENTS) errors.limit = 'Valor fora do limite permitido.';
    else monthlyLimit = parsed.value;
  }

  if (Object.keys(errors).length > 0) return err(errors);
  return ok({ name, kind: input.kind, icon: input.icon, monthlyLimit });
};

/* ---------- Estabelecimento ---------- */

export type MerchantFormInput = {
  readonly name: string;
  readonly statementName: string;
  readonly categoryId: string | null;
  readonly tags: readonly string[];
};

export type MerchantDraft = {
  readonly name: string;
  readonly statementName: string | null;
  readonly categoryId: string;
  readonly tags: readonly string[];
};

export type MerchantFormErrors = Partial<
  Record<'name' | 'statementName' | 'categoryId' | 'tags', string>
>;

export const emptyMerchantForm = (categoryId: string | null = null): MerchantFormInput => ({
  name: '',
  statementName: '',
  categoryId,
  tags: [],
});

export const merchantFormOf = (merchant: Merchant): MerchantFormInput => ({
  name: merchant.name,
  statementName: merchant.statementName ?? '',
  categoryId: merchant.categoryId,
  tags: merchant.tags,
});

export const validateMerchantForm = (
  input: MerchantFormInput,
): Result<MerchantDraft, MerchantFormErrors> => {
  const errors: MerchantFormErrors = {};
  const name = cleanName(input.name);
  const nameError = checkName(name, MERCHANT_NAME_MAX_LENGTH, 'Dê um nome para o estabelecimento.');
  if (nameError) errors.name = nameError;
  const statementName = cleanName(input.statementName);
  if (statementName.length > MERCHANT_NAME_MAX_LENGTH)
    errors.statementName = `Use no máximo ${MERCHANT_NAME_MAX_LENGTH} caracteres.`;
  if (!input.categoryId) errors.categoryId = 'Escolha a categoria.';
  const tags = [
    ...new Set(input.tags.map(normalizeTagName).filter((t): t is string => t !== null)),
  ];
  if (tags.length > MERCHANT_MAX_TAGS) errors.tags = `Use no máximo ${MERCHANT_MAX_TAGS} tags.`;

  if (Object.keys(errors).length > 0 || !input.categoryId) return err(errors);
  return ok({
    name,
    statementName: statementName === '' ? null : statementName,
    categoryId: input.categoryId,
    tags: tags.sort(),
  });
};

/* ---------- Tag ---------- */

export const validateTagName = (typed: string): Result<string, string> => {
  const name = normalizeTagName(typed);
  return name === null ? err('Use até 30 letras sem acento, números e hífens.') : ok(name);
};
