import type { CategoryIcon } from '../catalog/catalog';
import { Money } from '../money/money';
import { dayLabel } from '../transactions/dates';
import type { Direction, Transaction } from '../transactions/transaction';

/** Filtro "Lar · Só eu" pela visibilidade da conta: contas compartilhadas do lar, ou só as privadas do usuário. */
export type SummaryScope = 'HOUSEHOLD' | 'MINE';

export const SUMMARY_SCOPE_LABELS: Record<SummaryScope, string> = {
  HOUSEHOLD: 'Lar',
  MINE: 'Só eu',
};

export type CategorySpending = {
  readonly categoryId: string;
  readonly name: string;
  readonly icon: CategoryIcon;
  readonly spent: Money;
  readonly monthlyLimit: Money | null;
  /** Percentual do limite já gasto (arredondado para baixo), ou null sem limite. */
  readonly limitPercent: number | null;
  /** Chegou a 80% do limite: mostrar o aviso dentro do app. */
  readonly nearLimit: boolean;
  readonly overLimit: boolean;
};

/** Resumo do mês vindo da API: "Não conta nos gastos" já está fora dos totais. */
export type MonthSummary = {
  readonly month: string;
  readonly scope: SummaryScope;
  readonly income: Money;
  readonly expense: Money;
  readonly balance: Money;
  /** Do maior gasto para o menor. */
  readonly categories: readonly CategorySpending[];
};

/** Texto do aviso de limite (sem push e sem email: aparece na tela Início). */
export const limitAlertText = (c: CategorySpending): string => {
  const limit = c.monthlyLimit?.format() ?? '';
  return c.overLimit
    ? `${c.name} passou do limite: ${c.spent.format()} de ${limit}.`
    : `${c.name} chegou a ${c.limitPercent}% do limite: ${c.spent.format()} de ${limit}.`;
};

export const limitAlerts = (summary: MonthSummary): readonly CategorySpending[] =>
  summary.categories.filter((c) => c.nearLimit);

/** Largura da barra de cada categoria, relativa ao maior gasto (0 a 1). */
export const spendingShare = (summary: MonthSummary, c: CategorySpending): number => {
  const top = summary.categories[0]?.spent;
  return top?.isPositive() ? c.spent.ratioTo(top) : 0;
};

/** Os lançamentos do escopo: "Lar" fica com as contas compartilhadas; "Só eu", com as privadas do usuário. */
export const inScope = (
  transactions: readonly Transaction[],
  scope: SummaryScope,
): readonly Transaction[] => transactions.filter((t) => (scope === 'MINE' ? !t.shared : t.shared));

export type TransactionDay = {
  readonly date: string;
  readonly label: string;
  readonly items: readonly Transaction[];
};

/** Agrupa por dia, mantendo a ordem recebida (do mais recente para o mais antigo). */
export const groupByDay = (
  transactions: readonly Transaction[],
  today: string,
): readonly TransactionDay[] => {
  const days: { date: string; label: string; items: Transaction[] }[] = [];
  for (const t of transactions) {
    const last = days[days.length - 1];
    if (last && last.date === t.date) last.items.push(t);
    else days.push({ date: t.date, label: dayLabel(t.date, today), items: [t] });
  }
  return days;
};

/** Total de uma lista: saídas e entradas separadas e o saldo entre elas. */
export const listTotals = (
  transactions: readonly Transaction[],
): { readonly out: Money; readonly in: Money; readonly net: Money } => {
  const sum = (direction: Direction) =>
    transactions
      .filter((t) => t.direction === direction)
      .reduce((total, t) => total.add(t.amount), Money.zero());
  const out = sum('OUT');
  const income = sum('IN');
  return { out, in: income, net: income.subtract(out) };
};
