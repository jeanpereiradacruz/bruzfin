import { describe, expect, it } from 'vitest';
import { calendarDateOf, formatDayMonth, nextClosingDate } from './card-cycle';

describe('nextClosingDate', () => {
  it('fecha ainda neste mês se o dia não passou (inclusive hoje)', () => {
    expect(nextClosingDate(10, { year: 2026, month: 11, day: 2 })).toEqual({
      year: 2026,
      month: 11,
      day: 10,
    });
    expect(nextClosingDate(10, { year: 2026, month: 11, day: 10 })).toEqual({
      year: 2026,
      month: 11,
      day: 10,
    });
  });

  it('passou do dia: fecha no mês seguinte, virando o ano em dezembro', () => {
    expect(nextClosingDate(10, { year: 2026, month: 11, day: 11 })).toEqual({
      year: 2026,
      month: 12,
      day: 10,
    });
    expect(nextClosingDate(5, { year: 2026, month: 12, day: 20 })).toEqual({
      year: 2027,
      month: 1,
      day: 5,
    });
  });

  it('dia 31 em mês curto fecha no último dia', () => {
    expect(nextClosingDate(31, { year: 2026, month: 4, day: 1 })).toEqual({
      year: 2026,
      month: 4,
      day: 30,
    });
    expect(nextClosingDate(30, { year: 2027, month: 2, day: 3 })).toEqual({
      year: 2027,
      month: 2,
      day: 28,
    });
    expect(nextClosingDate(30, { year: 2028, month: 2, day: 3 }).day).toBe(29);
    expect(nextClosingDate(31, { year: 2026, month: 1, day: 31 })).toEqual({
      year: 2026,
      month: 1,
      day: 31,
    });
  });

  it('formata dd/mm e lê a data local', () => {
    expect(formatDayMonth({ year: 2026, month: 3, day: 5 })).toBe('05/03');
    expect(calendarDateOf(new Date(2026, 10, 2, 23, 59))).toEqual({
      year: 2026,
      month: 11,
      day: 2,
    });
  });
});
