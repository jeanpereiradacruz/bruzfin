import { getSummary, type MonthSummary as MonthSummaryResponse } from '@bruzfin/api-client';
import {
  CATEGORY_ICONS,
  type CategoryIcon,
  domainError,
  err,
  Money,
  type MonthSummary,
  ok,
  type Result,
  type SummaryError,
  type SummaryGateway,
  type SummaryScope,
  type YearMonth,
} from '@bruzfin/core';

const NOT_READY = 'Seu lar ainda está sendo preparado. Tente de novo em instantes.';
const UNAVAILABLE = 'Não foi possível falar com o BruzFin. Verifique sua conexão.';

const money = (value: string): Money => {
  const parsed = Money.fromDecimalString(value);
  if (!parsed.ok) throw new Error('Valor inválido na resposta da API');
  return parsed.value;
};

/** Ícone desconhecido (versão nova da API) vira o genérico. */
const icon = (value: string): CategoryIcon =>
  (CATEGORY_ICONS as readonly string[]).includes(value) ? (value as CategoryIcon) : 'OTHER';

export const toSummary = (dto: MonthSummaryResponse): MonthSummary => ({
  month: dto.month,
  scope: dto.scope,
  income: money(dto.income),
  expense: money(dto.expense),
  balance: money(dto.balance),
  categories: dto.categories.map((c) => ({
    categoryId: c.categoryId,
    name: c.name,
    icon: icon(c.icon),
    spent: money(c.spent),
    monthlyLimit: c.monthlyLimit == null ? null : money(c.monthlyLimit),
    limitPercent: c.limitPercent ?? null,
    nearLimit: c.nearLimit,
    overLimit: c.overLimit,
  })),
});

/** Adapter do `SummaryGateway` sobre o cliente gerado pelo orval. */
export class ApiSummaryGateway implements SummaryGateway {
  async summary(
    month: YearMonth,
    scope: SummaryScope,
  ): Promise<Result<MonthSummary, SummaryError>> {
    try {
      const response = await getSummary({ month, scope });
      if (response.status === 200) return ok(toSummary(response.data as MonthSummaryResponse));
      const code =
        typeof response.data === 'object' && response.data !== null && 'code' in response.data
          ? String((response.data as { code: unknown }).code)
          : '';
      return code === 'insights.household-not-ready'
        ? err(domainError('summary.not-ready', NOT_READY))
        : err(domainError('summary.unavailable', UNAVAILABLE));
    } catch {
      return err(domainError('summary.unavailable', UNAVAILABLE));
    }
  }
}
