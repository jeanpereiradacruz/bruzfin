import {
  type CategoryRequest,
  type CategoryResponse,
  createCategory,
  createMerchant,
  createTag,
  deleteCategory,
  deleteMerchant,
  deleteTag,
  listCategories,
  listMerchants,
  listTags,
  type MerchantRequest,
  type MerchantResponse,
  renameTag,
  type TagResponse,
  updateCategory,
  updateMerchant,
} from '@bruzfin/api-client';
import {
  type CatalogError,
  type CatalogErrorCode,
  type CatalogGateway,
  type Category,
  type CategoryDraft,
  domainError,
  err,
  type Merchant,
  type MerchantDraft,
  Money,
  ok,
  type Result,
  type Tag,
} from '@bruzfin/core';

const MESSAGES: Record<CatalogErrorCode, string> = {
  'catalog.not-ready': 'Seu lar ainda está sendo preparado. Tente de novo em instantes.',
  'catalog.not-found': 'Este cadastro não existe mais. Outro membro do lar pode ter excluído.',
  'catalog.invalid': 'Algum campo não foi aceito. Confira e tente de novo.',
  'catalog.name-taken': 'Já existe um cadastro com esse nome.',
  'catalog.last-category-of-kind':
    'Esta é a única categoria deste tipo. Crie outra antes de excluir ou mudar o tipo.',
  'catalog.too-many': 'O lar chegou ao limite de cadastros deste tipo.',
  'catalog.unavailable': 'Não foi possível falar com o BruzFin. Verifique sua conexão.',
};

/** Mensagens mais específicas para alguns `code` da API (a categoria do erro no app continua a mesma). */
const DETAILED: Record<string, string> = {
  'catalog.category-name-taken': 'Já existe uma categoria com esse nome.',
  'catalog.merchant-name-taken': 'Já existe um estabelecimento com esse nome.',
  'catalog.statement-name-taken': 'Outro estabelecimento já usa esse nome no extrato.',
  'catalog.tag-name-taken': 'Já existe uma tag com esse nome.',
  'catalog.too-many-categories': 'O lar chegou ao limite de 100 categorias.',
  'catalog.too-many-merchants': 'O lar chegou ao limite de 2.000 estabelecimentos.',
  'catalog.too-many-tags': 'O lar chegou ao limite de 500 tags.',
  'catalog.too-many-tags-on-merchant': 'Um estabelecimento pode ter até 10 tags padrão.',
  'catalog.category-not-found':
    'Esta categoria não existe mais. Outro membro do lar pode ter excluído.',
  'catalog.category-kind-in-use':
    'Esta categoria já tem lançamentos, então o tipo dela não pode mudar. Crie outra categoria.',
};

/** `code` dos Problem Details da API → erro do app. */
const API_CODES: Record<string, CatalogErrorCode> = {
  'catalog.household-not-ready': 'catalog.not-ready',
  'catalog.category-not-found': 'catalog.not-found',
  'catalog.merchant-not-found': 'catalog.not-found',
  'catalog.tag-not-found': 'catalog.not-found',
  'catalog.invalid-category-name': 'catalog.invalid',
  'catalog.invalid-merchant-name': 'catalog.invalid',
  'catalog.invalid-statement-name': 'catalog.invalid',
  'catalog.invalid-tag-name': 'catalog.invalid',
  'catalog.invalid-limit': 'catalog.invalid',
  'catalog.limit-only-for-expenses': 'catalog.invalid',
  'catalog.replacement-required': 'catalog.invalid',
  'catalog.invalid-replacement': 'catalog.invalid',
  'catalog.too-many-tags-on-merchant': 'catalog.invalid',
  'catalog.category-kind-in-use': 'catalog.invalid',
  'catalog.category-name-taken': 'catalog.name-taken',
  'catalog.merchant-name-taken': 'catalog.name-taken',
  'catalog.statement-name-taken': 'catalog.name-taken',
  'catalog.tag-name-taken': 'catalog.name-taken',
  'catalog.last-category-of-kind': 'catalog.last-category-of-kind',
  'catalog.too-many-categories': 'catalog.too-many',
  'catalog.too-many-merchants': 'catalog.too-many',
  'catalog.too-many-tags': 'catalog.too-many',
};

const failure = (code: CatalogErrorCode, message = MESSAGES[code]): Result<never, CatalogError> =>
  err(domainError(code, message));

type ApiResult = { readonly status: number; readonly data: unknown };

const toError = (response: ApiResult): Result<never, CatalogError> => {
  const apiCode =
    typeof response.data === 'object' && response.data !== null && 'code' in response.data
      ? String((response.data as { code: unknown }).code)
      : '';
  // 400 de validação (Bean Validation) não tem `code`: o formulário já valida antes.
  if (apiCode === '' && response.status === 400) return failure('catalog.invalid');
  const code = API_CODES[apiCode];
  return code ? failure(code, DETAILED[apiCode] ?? MESSAGES[code]) : failure('catalog.unavailable');
};

/** Limite da API ("1200.00") em centavos, sem float; ausente ou `null` vira `null`. */
const money = (value: string | null | undefined): Money | null => {
  if (value === undefined || value === null) return null;
  const parsed = Money.fromDecimalString(value);
  if (!parsed.ok) throw new Error('Valor inválido na resposta da API');
  return parsed.value;
};

export const toCategory = (dto: CategoryResponse): Category => ({
  id: dto.id,
  name: dto.name,
  kind: dto.kind,
  icon: dto.icon,
  monthlyLimit: money(dto.monthlyLimit),
  merchantCount: dto.merchantCount,
});

export const toMerchant = (dto: MerchantResponse): Merchant => ({
  id: dto.id,
  name: dto.name,
  // A API manda `null` quando não há nome no extrato.
  statementName: dto.statementName ?? null,
  categoryId: dto.categoryId,
  tags: dto.tags,
});

export const toTag = (dto: TagResponse): Tag => ({ id: dto.id, name: dto.name, usage: dto.usage });

export const toCategoryRequest = (draft: CategoryDraft): CategoryRequest => ({
  name: draft.name,
  kind: draft.kind,
  icon: draft.icon,
  ...(draft.monthlyLimit ? { monthlyLimit: draft.monthlyLimit.toDecimalString() } : {}),
});

export const toMerchantRequest = (draft: MerchantDraft): MerchantRequest => ({
  name: draft.name,
  ...(draft.statementName ? { statementName: draft.statementName } : {}),
  categoryId: draft.categoryId,
  tags: [...draft.tags],
});

const call = async <T>(
  request: () => Promise<ApiResult>,
  successStatus: number,
  convert: (data: never) => T,
): Promise<Result<T, CatalogError>> => {
  try {
    const response = await request();
    return response.status === successStatus
      ? ok(convert(response.data as never))
      : toError(response);
  } catch {
    return failure('catalog.unavailable');
  }
};

const none = () => undefined;

/** Adapter do `CatalogGateway` sobre o cliente gerado pelo orval. */
export class ApiCatalogGateway implements CatalogGateway {
  listCategories() {
    return call(
      () => listCategories(),
      200,
      (data: readonly CategoryResponse[]) => data.map(toCategory),
    );
  }

  createCategory(draft: CategoryDraft) {
    return call(() => createCategory(toCategoryRequest(draft)), 201, toCategory);
  }

  updateCategory(id: string, draft: CategoryDraft) {
    return call(() => updateCategory(id, toCategoryRequest(draft)), 200, toCategory);
  }

  removeCategory(id: string, moveTo: string) {
    return call(() => deleteCategory(id, { moveTo }), 204, none);
  }

  listMerchants() {
    return call(
      () => listMerchants(),
      200,
      (data: readonly MerchantResponse[]) => data.map(toMerchant),
    );
  }

  createMerchant(draft: MerchantDraft) {
    return call(() => createMerchant(toMerchantRequest(draft)), 201, toMerchant);
  }

  updateMerchant(id: string, draft: MerchantDraft) {
    return call(() => updateMerchant(id, toMerchantRequest(draft)), 200, toMerchant);
  }

  removeMerchant(id: string) {
    return call(() => deleteMerchant(id), 204, none);
  }

  listTags() {
    return call(
      () => listTags(),
      200,
      (data: readonly TagResponse[]) => data.map(toTag),
    );
  }

  createTag(name: string) {
    return call(() => createTag({ name }), 201, toTag);
  }

  renameTag(id: string, name: string) {
    return call(() => renameTag(id, { name }), 200, toTag);
  }

  removeTag(id: string) {
    return call(() => deleteTag(id), 204, none);
  }
}
