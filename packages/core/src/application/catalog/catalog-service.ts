import type { Category, Merchant, Tag } from '../../domain/catalog/catalog';
import {
  type CategoryFormErrors,
  type CategoryFormInput,
  type MerchantFormErrors,
  type MerchantFormInput,
  validateCategoryForm,
  validateMerchantForm,
  validateTagName,
} from '../../domain/catalog/catalog-form';
import type { DomainError } from '../../shared/domain-error';
import { err, type Result } from '../../shared/result';
import type { CatalogError, CatalogGateway } from './ports';

/** Formulário com campos inválidos: nada foi enviado. */
export type CatalogFormError<Fields> = DomainError<'catalog.invalid-form'> & {
  readonly fields: Fields;
};

export type CategorySaveError = CatalogError | CatalogFormError<CategoryFormErrors>;
export type MerchantSaveError = CatalogError | CatalogFormError<MerchantFormErrors>;
export type TagSaveError = CatalogError | CatalogFormError<{ readonly name?: string }>;

const invalid = <Fields>(fields: Fields): CatalogFormError<Fields> => ({
  code: 'catalog.invalid-form',
  message: 'Confira os campos destacados.',
  fields,
});

/** Casos de uso dos cadastros do lar no app. Os formulários são validados antes de ir à rede. */
export class CatalogService {
  constructor(private readonly gateway: CatalogGateway) {}

  categories(): Promise<Result<readonly Category[], CatalogError>> {
    return this.gateway.listCategories();
  }

  async saveCategory(
    input: CategoryFormInput,
    id?: string,
  ): Promise<Result<Category, CategorySaveError>> {
    const draft = validateCategoryForm(input);
    if (!draft.ok) return err(invalid(draft.error));
    return id === undefined
      ? this.gateway.createCategory(draft.value)
      : this.gateway.updateCategory(id, draft.value);
  }

  removeCategory(id: string, moveTo: string): Promise<Result<void, CatalogError>> {
    return this.gateway.removeCategory(id, moveTo);
  }

  merchants(): Promise<Result<readonly Merchant[], CatalogError>> {
    return this.gateway.listMerchants();
  }

  async saveMerchant(
    input: MerchantFormInput,
    id?: string,
  ): Promise<Result<Merchant, MerchantSaveError>> {
    const draft = validateMerchantForm(input);
    if (!draft.ok) return err(invalid(draft.error));
    return id === undefined
      ? this.gateway.createMerchant(draft.value)
      : this.gateway.updateMerchant(id, draft.value);
  }

  removeMerchant(id: string): Promise<Result<void, CatalogError>> {
    return this.gateway.removeMerchant(id);
  }

  tags(): Promise<Result<readonly Tag[], CatalogError>> {
    return this.gateway.listTags();
  }

  async saveTag(typed: string, id?: string): Promise<Result<Tag, TagSaveError>> {
    const name = validateTagName(typed);
    if (!name.ok) return err(invalid({ name: name.error }));
    return id === undefined
      ? this.gateway.createTag(name.value)
      : this.gateway.renameTag(id, name.value);
  }

  removeTag(id: string): Promise<Result<void, CatalogError>> {
    return this.gateway.removeTag(id);
  }
}
