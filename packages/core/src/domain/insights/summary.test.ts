import { describe, expect, it } from 'vitest';
import { Money } from '../money/money';
import type { Transaction } from '../transactions/transaction';
import {
  type CategorySpending,
  groupByDay,
  inScope,
  limitAlerts,
  limitAlertText,
  listTotals,
  type MonthSummary,
  spendingShare,
} from './summary';

const spending = (
  name: string,
  cents: number,
  limitCents: number | null,
  extra: Partial<CategorySpending> = {},
): CategorySpending => ({
  categoryId: name,
  name,
  icon: 'OTHER',
  spent: Money.fromCents(cents),
  monthlyLimit: limitCents === null ? null : Money.fromCents(limitCents),
  limitPercent: limitCents === null ? null : Math.floor((cents * 100) / limitCents),
  nearLimit: limitCents !== null && cents >= limitCents * 0.8,
  overLimit: limitCents !== null && cents > limitCents,
  ...extra,
});

const summary: MonthSummary = {
  month: '2026-11',
  scope: 'HOUSEHOLD',
  income: Money.fromCents(850000),
  expense: Money.fromCents(40000),
  balance: Money.fromCents(810000),
  categories: [
    spending('Alimentação', 25000, 30000),
    spending('Saúde', 12000, 10000),
    spending('Lazer', 3000, null),
  ],
};

const tx = (
  id: string,
  date: string,
  direction: Transaction['direction'],
  cents: number,
  mine = true,
) =>
  ({
    id,
    accountId: 'acc',
    direction,
    amount: Money.fromCents(cents),
    description: id,
    merchantId: null,
    categoryId: 'c',
    date,
    tags: [],
    createdByMe: mine,
    shared: !mine,
  }) satisfies Transaction;

describe('resumo do mês', () => {
  it('avisos de limite: perto do limite e estourado', () => {
    expect(limitAlerts(summary).map((c) => c.name)).toEqual(['Alimentação', 'Saúde']);
    expect(limitAlertText(summary.categories[0] as CategorySpending)).toBe(
      'Alimentação chegou a 83% do limite: R$ 250,00 de R$ 300,00.',
    );
    expect(limitAlertText(summary.categories[1] as CategorySpending)).toBe(
      'Saúde passou do limite: R$ 120,00 de R$ 100,00.',
    );
  });

  it('barra relativa ao maior gasto', () => {
    expect(spendingShare(summary, summary.categories[0] as CategorySpending)).toBe(1);
    expect(spendingShare(summary, summary.categories[2] as CategorySpending)).toBeCloseTo(0.12);
    expect(
      spendingShare({ ...summary, categories: [] }, summary.categories[0] as CategorySpending),
    ).toBe(0);
  });
});

describe('lista de lançamentos', () => {
  const list = [
    tx('a', '2026-11-02', 'OUT', 21437),
    tx('b', '2026-11-02', 'OUT', 6290, false),
    tx('c', '2026-11-01', 'IN', 850000, false),
  ];

  it('agrupa por dia com rótulo', () => {
    const days = groupByDay(list, '2026-11-02');
    expect(days.map((d) => [d.label, d.items.length])).toEqual([
      ['Hoje, 2 nov.', 2],
      ['Ontem, 1 nov.', 1],
    ]);
  });

  it('totais; "Só eu" = contas privadas, "Lar" = compartilhadas', () => {
    const totals = listTotals(list);
    expect(totals.out.cents).toBe(27727);
    expect(totals.in.cents).toBe(850000);
    expect(totals.net.cents).toBe(822273);
    expect(inScope(list, 'MINE').map((t) => t.id)).toEqual(['a']);
    expect(inScope(list, 'HOUSEHOLD').map((t) => t.id)).not.toContain('a');
    expect(inScope(list, 'HOUSEHOLD')).toHaveLength(list.length - 1);
  });
});
