import { describe, expect, it } from 'vitest';
import type { Category, Merchant } from '../catalog/catalog';
import { Money } from '../money/money';
import {
  columnOption,
  defaultDescription,
  type ImportPreview,
  importSummary,
  mappingError,
  needsMapping,
  pendingLabel,
  type ReviewItem,
  readyToAdd,
  reviewDescription,
  suggestionText,
} from './review';

const money = (value: string): Money => {
  const parsed = Money.fromDecimalString(value);
  if (!parsed.ok) throw new Error(value);
  return parsed.value;
};

const item = (changes: Partial<ReviewItem> = {}): ReviewItem => ({
  id: 'r-1',
  accountId: 'acc-1',
  origin: 'NOTIFICATION',
  direction: 'OUT',
  amount: money('45.90'),
  date: '2026-11-02',
  bankText: 'Compra aprovada em PADARIA BOM GRAO',
  suggestion: 'STATEMENT',
  merchantId: 'm-1',
  categoryId: 'cat-food',
  tags: [],
  duplicate: false,
  ...changes,
});

const categories = [
  {
    id: 'cat-food',
    name: 'Alimentação',
    kind: 'EXPENSE',
    icon: 'FOOD',
    monthlyLimit: null,
    merchantCount: 1,
  },
] as unknown as Category[];
const merchants = [{ id: 'm-1', name: 'Padaria Bom Grão' }] as unknown as Merchant[];

describe('fila Para revisar', () => {
  it('sugestão com estabelecimento, só categoria, da última vez ou nenhuma', () => {
    expect(suggestionText(item(), merchants, categories)).toBe(
      'Sugestão: Padaria Bom Grão · Alimentação',
    );
    expect(
      suggestionText(item({ merchantId: null, suggestion: 'HISTORY' }), merchants, categories),
    ).toBe('Sugestão: Alimentação (como da última vez)');
    expect(
      suggestionText(item({ categoryId: null, suggestion: 'NONE' }), merchants, categories),
    ).toBe('Sem sugestão: escolha a categoria');
  });

  it('adicionar todos só leva quem tem categoria e não parece repetido', () => {
    expect(readyToAdd(item())).toBe(true);
    expect(readyToAdd(item({ duplicate: true }))).toBe(false);
    expect(readyToAdd(item({ categoryId: null }))).toBe(false);
  });

  it('descrição digitada: sem espaços nas pontas, até 60 caracteres; vazia fica com o padrão', () => {
    expect(reviewDescription('  Almoço com cliente  ')).toBe('Almoço com cliente');
    expect(reviewDescription('   ')).toBeNull();
    expect(reviewDescription(undefined)).toBeNull();
    expect(reviewDescription('x'.repeat(70))).toHaveLength(60);
  });

  it('descrição padrão: estabelecimento sugerido ou texto do banco', () => {
    expect(defaultDescription(item(), merchants)).toBe('Padaria Bom Grão');
    expect(defaultDescription(item({ merchantId: null }), merchants)).toBe(
      'Compra aprovada em PADARIA BOM GRAO',
    );
  });

  it('aviso do Início no singular e no plural', () => {
    expect(pendingLabel(1)).toBe('1 compra para revisar');
    expect(pendingLabel(3)).toBe('3 compras para revisar');
  });
});

describe('importação', () => {
  const preview: ImportPreview = {
    format: 'CSV',
    columns: ['Coluna 1', 'Coluna 2', 'Coluna 3'],
    sample: [
      ['', 'PADARIA', '-45,90'],
      ['02/11/2026', 'MERCADO', '-10,00'],
    ],
    mapping: null,
    rows: 2,
  };

  it('planilha sem cabeçalho pede as colunas; OFX e reconhecida não', () => {
    expect(needsMapping(preview)).toBe(true);
    expect(needsMapping({ ...preview, mapping: { date: 0, description: 1, amount: 2 } })).toBe(
      false,
    );
    expect(needsMapping({ ...preview, format: 'OFX' })).toBe(false);
  });

  it('opção de coluna com o primeiro exemplo preenchido', () => {
    expect(columnOption(preview, 0)).toBe('Coluna 1 (ex.: 02/11/2026)');
    expect(columnOption(preview, 2)).toBe('Coluna 3 (ex.: -45,90)');
    expect(columnOption({ ...preview, sample: [] }, 1)).toBe('Coluna 2');
  });

  it('colunas escolhidas: todas e diferentes', () => {
    expect(mappingError({ date: 0, description: 1 })).toMatch(/Escolha a coluna/);
    expect(mappingError({ date: 0, description: 0, amount: 2 })).toMatch(/diferentes/);
    expect(mappingError({ date: 0, description: 1, amount: 2 })).toBeNull();
  });

  it('resumo da importação', () => {
    const base = {
      format: 'CSV' as const,
      read: 10,
      added: 8,
      repeated: 1,
      duplicates: 2,
      skipped: 3,
    };
    expect(importSummary(base)).toBe(
      '8 compras para revisar · 2 parecem repetidas · 1 já tinha vindo · 3 linhas ignoradas',
    );
    expect(importSummary({ ...base, added: 0, duplicates: 0, repeated: 10, skipped: 0 })).toBe(
      'Nenhuma compra nova · 10 já tinham vindo',
    );
    expect(importSummary({ ...base, read: 0 })).toBe('Nenhuma compra encontrada no arquivo.');
  });
});
