const MONTHS_SHORT = [
  'jan.',
  'fev.',
  'mar.',
  'abr.',
  'mai.',
  'jun.',
  'jul.',
  'ago.',
  'set.',
  'out.',
  'nov.',
  'dez.',
] as const;

const MONTHS = [
  'Janeiro',
  'Fevereiro',
  'Março',
  'Abril',
  'Maio',
  'Junho',
  'Julho',
  'Agosto',
  'Setembro',
  'Outubro',
  'Novembro',
  'Dezembro',
] as const;

const pad = (n: number) => String(n).padStart(2, '0');

/** Data local do aparelho como `AAAA-MM-DD`. */
export const isoDate = (date: Date): string =>
  `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;

/** Soma dias a uma data `AAAA-MM-DD` (sem fuso: conta em UTC). */
export const addDays = (iso: string, days: number): string => {
  const [y, m, d] = iso.split('-').map(Number) as [number, number, number];
  const date = new Date(Date.UTC(y, m - 1, d + days));
  return `${date.getUTCFullYear()}-${pad(date.getUTCMonth() + 1)}-${pad(date.getUTCDate())}`;
};

/** `AAAA-MM-DD` válido de verdade (sem 31/02). */
export const isValidIsoDate = (iso: string): boolean => {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso);
  if (!match) return false;
  const [y, m, d] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(Date.UTC(y, m - 1, d));
  return date.getUTCFullYear() === y && date.getUTCMonth() === m - 1 && date.getUTCDate() === d;
};

/** "02/11/2026" vira "2026-11-02"; null se não for uma data. */
export const parseBrDate = (typed: string): string | null => {
  const match = /^\s*(\d{1,2})\/(\d{1,2})\/(\d{4})\s*$/.exec(typed);
  if (!match) return null;
  const iso = `${match[3]}-${pad(Number(match[2]))}-${pad(Number(match[1]))}`;
  return isValidIsoDate(iso) ? iso : null;
};

/** "2026-11-02" vira "02/11/2026". */
export const formatBrDate = (iso: string): string => {
  const [y, m, d] = iso.split('-');
  return `${d}/${m}/${y}`;
};

/** Rótulo do dia na lista: "Hoje, 2 nov.", "Ontem, 1 nov." ou "28 out." (com o ano se for outro). */
export const dayLabel = (iso: string, today: string): string => {
  const [y, m, d] = iso.split('-').map(Number) as [number, number, number];
  const short = `${d} ${MONTHS_SHORT[m - 1]}`;
  if (iso === today) return `Hoje, ${short}`;
  if (iso === addDays(today, -1)) return `Ontem, ${short}`;
  return today.startsWith(`${y}-`) ? short : `${short} ${y}`;
};

/** Mês `AAAA-MM`. */
export type YearMonth = string;

export const monthOf = (iso: string): YearMonth => iso.slice(0, 7);

export const addMonths = (month: YearMonth, delta: number): YearMonth => {
  const [y, m] = month.split('-').map(Number) as [number, number];
  const index = y * 12 + (m - 1) + delta;
  return `${Math.floor(index / 12)}-${pad((index % 12) + 1)}`;
};

/** "2026-11" vira "Novembro 2026". */
export const monthLabel = (month: YearMonth): string => {
  const [y, m] = month.split('-').map(Number) as [number, number];
  return `${MONTHS[m - 1]} ${y}`;
};
