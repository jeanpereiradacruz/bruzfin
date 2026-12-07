import { describe, expect, it, vi } from 'vitest';
import type { Category, Merchant, Tag } from '../../domain/catalog/catalog';
import { emptyCategoryForm, emptyMerchantForm } from '../../domain/catalog/catalog-form';
import { Money } from '../../domain/money/money';
import { ok } from '../../shared/result';
import { CatalogService } from './catalog-service';
import type { CatalogGateway } from './ports';

const food: Category = {
  id: 'c1',
  name: 'Alimentação',
  kind: 'EXPENSE',
  icon: 'FOOD',
  monthlyLimit: null,
  merchantCount: 0,
};
const bakery: Merchant = {
  id: 'm1',
  name: 'Padaria',
  statementName: null,
  categoryId: 'c1',
  tags: [],
};
const tag: Tag = { id: 't1', name: 'mercado', usage: 0 };

const setup = () => {
  const gateway: CatalogGateway = {
    listCategories: vi.fn(async () => ok([food])),
    createCategory: vi.fn(async () => ok(food)),
    updateCategory: vi.fn(async () => ok(food)),
    removeCategory: vi.fn(async () => ok(undefined)),
    listMerchants: vi.fn(async () => ok([bakery])),
    createMerchant: vi.fn(async () => ok(bakery)),
    updateMerchant: vi.fn(async () => ok(bakery)),
    removeMerchant: vi.fn(async () => ok(undefined)),
    listTags: vi.fn(async () => ok([tag])),
    createTag: vi.fn(async () => ok(tag)),
    renameTag: vi.fn(async () => ok(tag)),
    removeTag: vi.fn(async () => ok(undefined)),
  };
  return { gateway, service: new CatalogService(gateway) };
};

describe('CatalogService', () => {
  it('categoria: sem id cria, com id altera, com o formulário validado', async () => {
    const { gateway, service } = setup();
    const form = { ...emptyCategoryForm(), name: ' Pets ', limit: '300' };

    await service.saveCategory(form);
    await service.saveCategory(form, 'c1');

    const draft = {
      name: 'Pets',
      kind: 'EXPENSE',
      icon: 'OTHER',
      monthlyLimit: Money.fromCents(30000),
    };
    expect(gateway.createCategory).toHaveBeenCalledWith(draft);
    expect(gateway.updateCategory).toHaveBeenCalledWith('c1', draft);
  });

  it('formulário inválido não vai à rede', async () => {
    const { gateway, service } = setup();

    const category = await service.saveCategory(emptyCategoryForm());
    const merchant = await service.saveMerchant(emptyMerchantForm());
    const tagResult = await service.saveTag('!!');

    expect(category.ok || category.error.code).toBe('catalog.invalid-form');
    expect(merchant.ok || merchant.error.code).toBe('catalog.invalid-form');
    expect(!tagResult.ok && 'fields' in tagResult.error && tagResult.error.fields).toEqual({
      name: 'Use até 30 letras sem acento, números e hífens.',
    });
    expect(gateway.createCategory).not.toHaveBeenCalled();
    expect(gateway.createMerchant).not.toHaveBeenCalled();
    expect(gateway.createTag).not.toHaveBeenCalled();
  });

  it('estabelecimento e tag: cria ou altera com nomes normalizados; exclusões repassam', async () => {
    const { gateway, service } = setup();

    await service.saveMerchant(
      { ...emptyMerchantForm('c1'), name: 'Padaria', tags: ['#Pão'] },
      'm1',
    );
    await service.saveTag('#Compras do Mês');
    await service.saveTag('Super', 't1');
    await service.removeCategory('c1', 'c2');
    await service.removeMerchant('m1');
    await service.removeTag('t1');

    expect(gateway.updateMerchant).toHaveBeenCalledWith('m1', {
      name: 'Padaria',
      statementName: null,
      categoryId: 'c1',
      tags: ['pao'],
    });
    expect(gateway.createTag).toHaveBeenCalledWith('compras-do-mes');
    expect(gateway.renameTag).toHaveBeenCalledWith('t1', 'super');
    expect(gateway.removeCategory).toHaveBeenCalledWith('c1', 'c2');
    expect(gateway.removeMerchant).toHaveBeenCalledWith('m1');
    expect(gateway.removeTag).toHaveBeenCalledWith('t1');
    expect(await service.categories()).toEqual(ok([food]));
    expect(await service.merchants()).toEqual(ok([bakery]));
    expect(await service.tags()).toEqual(ok([tag]));
  });
});
