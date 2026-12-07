import { describe, expect, it } from 'vitest';
import { Money } from '../money/money';
import {
  type Category,
  merchantCountLabel,
  normalizeTagName,
  replacementOptions,
  tagUsageLabel,
} from './catalog';
import {
  categoryFormOf,
  emptyCategoryForm,
  emptyMerchantForm,
  merchantFormOf,
  validateCategoryForm,
  validateMerchantForm,
  validateTagName,
} from './catalog-form';

const category = (
  id: string,
  kind: Category['kind'],
  monthlyLimit: Money | null = null,
): Category => ({
  id,
  name: `Categoria ${id}`,
  kind,
  icon: 'OTHER',
  monthlyLimit,
  merchantCount: 0,
});

describe('normalizeTagName', () => {
  it.each([
    ['mercado', 'mercado'],
    ['#Compras do Mês', 'compras-do-mes'],
    ['  ## Farmácia ', 'farmacia'],
    ['fim_de  semana', 'fim-de-semana'],
    ['uber--99', 'uber-99'],
  ])('normaliza %p como a API (%p)', (typed, expected) => {
    expect(normalizeTagName(typed)).toBe(expected);
  });

  it.each(['', '#', 'café!', '-mercado', 'x'.repeat(31)])('recusa %p', (typed) => {
    expect(normalizeTagName(typed)).toBeNull();
  });
});

describe('replacementOptions', () => {
  it('só outras categorias do mesmo tipo', () => {
    const all = [category('a', 'EXPENSE'), category('b', 'EXPENSE'), category('c', 'INCOME')];
    expect(replacementOptions(all, all[0] as Category).map((c) => c.id)).toEqual(['b']);
  });
});

describe('textos de apoio', () => {
  it('pluraliza estabelecimentos e usos', () => {
    expect(merchantCountLabel(0)).toBe('Nenhum estabelecimento');
    expect(merchantCountLabel(1)).toBe('1 estabelecimento');
    expect(merchantCountLabel(3)).toBe('3 estabelecimentos');
    expect(tagUsageLabel(0)).toBe('Nenhum uso ainda');
    expect(tagUsageLabel(1)).toBe('1 uso');
    expect(tagUsageLabel(14)).toBe('14 usos');
  });
});

describe('validateCategoryForm', () => {
  it('limpa o nome e lê o limite em reais', () => {
    const result = validateCategoryForm({
      ...emptyCategoryForm(),
      name: '  Casa   e contas ',
      limit: '1.200,50',
    });
    expect(result).toEqual({
      ok: true,
      value: {
        name: 'Casa e contas',
        kind: 'EXPENSE',
        icon: 'OTHER',
        monthlyLimit: Money.fromCents(120050),
      },
    });
  });

  it('ignora o limite fora de Saídas', () => {
    const result = validateCategoryForm({
      name: 'Salário',
      kind: 'INCOME',
      icon: 'WALLET',
      limit: '500',
    });
    expect(result.ok && result.value.monthlyLimit).toBeNull();
  });

  it('aponta nome vazio, longo e limite inválido ou zero', () => {
    expect(validateCategoryForm({ ...emptyCategoryForm(), limit: '0' })).toEqual({
      ok: false,
      error: {
        name: 'Dê um nome para a categoria.',
        limit: 'O limite precisa ser maior que zero.',
      },
    });
    const long = validateCategoryForm({
      ...emptyCategoryForm(),
      name: 'x'.repeat(41),
      limit: 'abc',
    });
    expect(long.ok).toBe(false);
    expect(!long.ok && long.error.name).toBe('Use no máximo 40 caracteres.');
    expect(!long.ok && long.error.limit).toBeTruthy();
  });

  it('preenche o formulário para editar', () => {
    const food = {
      ...category('a', 'EXPENSE', Money.fromCents(120000)),
      name: 'Alimentação',
      icon: 'FOOD' as const,
    };
    expect(categoryFormOf(food)).toEqual({
      name: 'Alimentação',
      kind: 'EXPENSE',
      icon: 'FOOD',
      limit: '1.200,00',
    });
    expect(categoryFormOf(category('b', 'INCOME')).limit).toBe('');
  });
});

describe('validateMerchantForm', () => {
  it('normaliza as tags, tira repetidas e deixa o extrato vazio como ausente', () => {
    const result = validateMerchantForm({
      name: ' Padaria  Bom Grão ',
      statementName: '  ',
      categoryId: 'cat',
      tags: ['#Padaria', 'padaria', 'Café da manhã', '!!!'],
    });
    expect(result).toEqual({
      ok: true,
      value: {
        name: 'Padaria Bom Grão',
        statementName: null,
        categoryId: 'cat',
        tags: ['cafe-da-manha', 'padaria'],
      },
    });
  });

  it('exige nome e categoria; no máximo 10 tags', () => {
    const result = validateMerchantForm({
      ...emptyMerchantForm(),
      tags: Array.from({ length: 11 }, (_, i) => `t${i}`),
    });
    expect(result).toEqual({
      ok: false,
      error: {
        name: 'Dê um nome para o estabelecimento.',
        categoryId: 'Escolha a categoria.',
        tags: 'Use no máximo 10 tags.',
      },
    });
  });

  it('preenche o formulário para editar', () => {
    expect(
      merchantFormOf({
        id: 'm',
        name: 'Posto',
        statementName: null,
        categoryId: 'c',
        tags: ['combustivel'],
      }),
    ).toEqual({ name: 'Posto', statementName: '', categoryId: 'c', tags: ['combustivel'] });
  });
});

describe('validateTagName', () => {
  it('normaliza ou explica', () => {
    expect(validateTagName('#Mercado')).toEqual({ ok: true, value: 'mercado' });
    expect(validateTagName('!!')).toEqual({
      ok: false,
      error: 'Use até 30 letras sem acento, números e hífens.',
    });
  });
});
