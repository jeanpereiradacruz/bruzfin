import { describe, expect, it } from 'vitest';
import type { Category, Merchant } from '../catalog/catalog';
import { Money } from '../money/money';
import {
  addDays,
  addMonths,
  dayLabel,
  formatBrDate,
  isValidIsoDate,
  monthLabel,
  parseBrDate,
} from './dates';
import { categoriesFor, signedAmount, suggestMerchants } from './transaction';
import {
  addTag,
  applyMerchant,
  changeDirection,
  emptyTransactionForm,
  validateTransactionForm,
} from './transaction-form';

const category = (id: string, kind: Category['kind']): Category => ({
  id,
  name: id,
  kind,
  icon: 'OTHER',
  monthlyLimit: null,
  merchantCount: 0,
});
const FOOD = category('food', 'EXPENSE');
const SALARY = category('salary', 'INCOME');
const TRANSFER = category('transfer', 'TRANSFER');
const CATEGORIES = [SALARY, TRANSFER, FOOD];
const TODAY = '2026-11-02';

const merchant = (name: string, categoryId = 'food', tags: string[] = []): Merchant => ({
  id: name,
  name,
  statementName: null,
  categoryId,
  tags,
});

describe('datas', () => {
  it('converte entre pt-BR e AAAA-MM-DD e recusa datas que não existem', () => {
    expect(parseBrDate('2/11/2026')).toBe('2026-11-02');
    expect(parseBrDate('31/02/2026')).toBeNull();
    expect(parseBrDate('amanhã')).toBeNull();
    expect(formatBrDate('2026-11-02')).toBe('02/11/2026');
    expect(isValidIsoDate('2026-02-29')).toBe(false);
    expect(isValidIsoDate('2028-02-29')).toBe(true);
  });

  it('soma dias e meses atravessando o ano', () => {
    expect(addDays('2026-01-01', -1)).toBe('2025-12-31');
    expect(addMonths('2026-01', -1)).toBe('2025-12');
    expect(addMonths('2026-12', 1)).toBe('2027-01');
    expect(monthLabel('2026-11')).toBe('Novembro 2026');
  });

  it('rótulo do dia: hoje, ontem, outro dia e outro ano', () => {
    expect(dayLabel('2026-11-02', TODAY)).toBe('Hoje, 2 nov.');
    expect(dayLabel('2026-11-01', TODAY)).toBe('Ontem, 1 nov.');
    expect(dayLabel('2026-10-28', TODAY)).toBe('28 out.');
    expect(dayLabel('2025-12-31', TODAY)).toBe('31 dez. 2025');
  });
});

describe('lançamento', () => {
  it('valor sempre com sinal', () => {
    expect(signedAmount({ direction: 'OUT', amount: Money.fromCents(21437) })).toBe('− R$ 214,37');
    expect(signedAmount({ direction: 'IN', amount: Money.fromCents(850000) })).toBe(
      '+ R$ 8.500,00',
    );
  });

  it('categorias por direção, com a transferência depois', () => {
    expect(categoriesFor(CATEGORIES, 'OUT').map((c) => c.id)).toEqual(['food', 'transfer']);
    expect(categoriesFor(CATEGORIES, 'IN').map((c) => c.id)).toEqual(['salary', 'transfer']);
  });

  it('sugere estabelecimentos sem acento, os que começam com o texto primeiro', () => {
    const list = [
      merchant('Supermercado Pão de Mel'),
      merchant('Padaria Pão Quente'),
      merchant('Posto'),
    ];
    expect(suggestMerchants(list, 'pao').map((m) => m.name)).toEqual([
      'Supermercado Pão de Mel',
      'Padaria Pão Quente',
    ]);
    expect(suggestMerchants(list, 'pa').map((m) => m.name)[0]).toBe('Padaria Pão Quente');
    expect(suggestMerchants(list, '')).toEqual([]);
    expect(suggestMerchants(list, 'posto')).toEqual([]);
  });
});

describe('formulário de lançamento', () => {
  it('escolher o estabelecimento preenche nome, categoria e tags padrão', () => {
    const form = applyMerchant(
      emptyTransactionForm(TODAY),
      merchant('Padaria', 'food', ['padaria']),
      CATEGORIES,
    );
    expect(form).toMatchObject({
      description: 'Padaria',
      merchantId: 'Padaria',
      categoryId: 'food',
    });
    expect(form.tags).toEqual(['padaria']);

    const income = applyMerchant(emptyTransactionForm(TODAY, 'IN'), merchant('Loja'), CATEGORIES);
    expect(income.categoryId).toBeNull();
  });

  it('trocar a direção solta a categoria que não serve mais', () => {
    const form = { ...emptyTransactionForm(TODAY), categoryId: 'food' };
    expect(changeDirection(form, 'IN', CATEGORIES).categoryId).toBeNull();
    expect(changeDirection({ ...form, categoryId: 'transfer' }, 'IN', CATEGORIES).categoryId).toBe(
      'transfer',
    );
  });

  it('adiciona tag normalizada, sem repetir e até 10', () => {
    const one = addTag(emptyTransactionForm(TODAY), '#Compras do Mês');
    expect(one.ok && one.value.tags).toEqual(['compras-do-mes']);
    expect(addTag(emptyTransactionForm(TODAY), '!!!').ok).toBe(false);
    const full = {
      ...emptyTransactionForm(TODAY),
      tags: Array.from({ length: 10 }, (_, i) => `t${i}`),
    };
    expect(addTag(full, 'outra').ok).toBe(false);
  });

  it('valida tudo e devolve o rascunho em centavos', () => {
    const result = validateTransactionForm(
      {
        ...emptyTransactionForm(TODAY, 'OUT', 'acc'),
        amount: '1.214,37',
        description: '  Supermercado   Pão ',
        categoryId: 'food',
        tags: ['mercado', 'mercado'],
      },
      CATEGORIES,
      TODAY,
    );
    expect(result.ok && result.value).toMatchObject({
      accountId: 'acc',
      description: 'Supermercado Pão',
      categoryId: 'food',
      date: TODAY,
      tags: ['mercado'],
    });
    expect(result.ok && result.value.amount.cents).toBe(121437);
  });

  it('mostra o erro de cada campo', () => {
    const result = validateTransactionForm(
      { ...emptyTransactionForm(TODAY, 'IN'), amount: '0', categoryId: 'food', date: '2027-11-04' },
      CATEGORIES,
      TODAY,
    );
    expect(result.ok ? null : result.error).toEqual({
      amount: 'O valor precisa ser maior que zero.',
      description: 'Informe a origem.',
      categoryId: 'Escolha uma categoria de entrada.',
      accountId: 'Escolha a conta.',
      date: 'Use uma data a partir de 2000 e até um ano à frente.',
    });
  });
});
