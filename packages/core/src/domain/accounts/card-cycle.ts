/** Data de calendário sem fuso (mês de 1 a 12). */
export type CalendarDate = {
  readonly year: number;
  readonly month: number;
  readonly day: number;
};

const daysInMonth = (year: number, month: number): number =>
  new Date(Date.UTC(year, month, 0)).getUTCDate();

const dayIn = (year: number, month: number, day: number): CalendarDate => ({
  year,
  month,
  day: Math.min(day, daysInMonth(year, month)),
});

/**
 * Próximo fechamento da fatura a partir de hoje (inclusive). Dia 31 em mês de 30 dias, ou 29–31 em
 * fevereiro, fecha no último dia do mês.
 */
export const nextClosingDate = (closingDay: number, today: CalendarDate): CalendarDate => {
  const thisMonth = dayIn(today.year, today.month, closingDay);
  if (today.day <= thisMonth.day) return thisMonth;
  const nextYear = today.month === 12 ? today.year + 1 : today.year;
  const nextMonth = today.month === 12 ? 1 : today.month + 1;
  return dayIn(nextYear, nextMonth, closingDay);
};

export const calendarDateOf = (date: Date): CalendarDate => ({
  year: date.getFullYear(),
  month: date.getMonth() + 1,
  day: date.getDate(),
});

/** "10/11". */
export const formatDayMonth = (date: CalendarDate): string =>
  `${String(date.day).padStart(2, '0')}/${String(date.month).padStart(2, '0')}`;
