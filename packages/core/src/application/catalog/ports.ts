import type { Category, Merchant, Tag } from '../../domain/catalog/catalog';
import type { CategoryDraft, MerchantDraft } from '../../domain/catalog/catalog-form';
import type { DomainError } from '../../shared/domain-error';
import type { Result } from '../../shared/result';

export type CatalogErrorCode =
  /** O lar automático ainda está sendo criado. */
  | 'catalog.not-ready'
  /** Categoria, estabelecimento ou tag não existe mais (outro membro excluiu). */
  | 'catalog.not-found'
  /** Algum campo foi recusado pela API (o formulário já valida antes). */
  | 'catalog.invalid'
  /** Já existe um cadastro com esse nome (ou nome no extrato). */
  | 'catalog.name-taken'
  /** Única categoria do tipo: não pode ser excluída nem mudar de tipo. */
  | 'catalog.last-category-of-kind'
  | 'catalog.too-many'
  /** Sem internet, API fora do ar ou resposta inesperada. */
  | 'catalog.unavailable';
export type CatalogError = DomainError<CatalogErrorCode>;

/** Porta para a API de cadastros (`/api/v1/categories`, `/merchants`, `/tags`). */
export interface CatalogGateway {
  listCategories(): Promise<Result<readonly Category[], CatalogError>>;
  createCategory(draft: CategoryDraft): Promise<Result<Category, CatalogError>>;
  updateCategory(id: string, draft: CategoryDraft): Promise<Result<Category, CatalogError>>;
  /** Move estabelecimentos e lançamentos para `moveTo` (mesmo tipo) e exclui. */
  removeCategory(id: string, moveTo: string): Promise<Result<void, CatalogError>>;

  listMerchants(): Promise<Result<readonly Merchant[], CatalogError>>;
  createMerchant(draft: MerchantDraft): Promise<Result<Merchant, CatalogError>>;
  updateMerchant(id: string, draft: MerchantDraft): Promise<Result<Merchant, CatalogError>>;
  removeMerchant(id: string): Promise<Result<void, CatalogError>>;

  listTags(): Promise<Result<readonly Tag[], CatalogError>>;
  createTag(name: string): Promise<Result<Tag, CatalogError>>;
  renameTag(id: string, name: string): Promise<Result<Tag, CatalogError>>;
  removeTag(id: string): Promise<Result<void, CatalogError>>;
}
