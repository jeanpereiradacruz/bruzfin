import type { Category, Merchant } from '../catalog/catalog';
import type { Money } from '../money/money';
import type { Direction } from '../transactions/transaction';

/** De onde veio a compra que espera confirmação. */
export type ReviewOrigin = 'FILE' | 'NOTIFICATION';

/** Como a sugestão foi achada: nome no extrato do estabelecimento, última confirmação do mesmo texto, nenhuma. */
export type SuggestionSource = 'STATEMENT' | 'HISTORY' | 'NONE';

/** Compra na fila "Para revisar": só vira lançamento quando alguém confirma. */
export type ReviewItem = {
  readonly id: string;
  readonly accountId: string;
  readonly origin: ReviewOrigin;
  readonly direction: Direction;
  readonly amount: Money;
  /** `AAAA-MM-DD`. */
  readonly date: string;
  /** Texto como veio do banco (linha do extrato ou notificação). */
  readonly bankText: string;
  readonly suggestion: SuggestionSource;
  readonly merchantId: string | null;
  readonly categoryId: string | null;
  readonly tags: readonly string[];
  /** Parece já existir (lançamento ou item de outra origem): fica de fora do "Adicionar todos". */
  readonly duplicate: boolean;
};

export const REVIEW_ORIGIN_LABELS: Readonly<Record<ReviewOrigin, string>> = {
  FILE: 'Extrato do banco',
  NOTIFICATION: 'Notificação',
};

/** Entra no "Adicionar todos": tem categoria sugerida e não parece repetida. */
export const readyToAdd = (item: ReviewItem): boolean =>
  !item.duplicate && item.categoryId !== null;

/** Limite da descrição do lançamento (igual ao da API). */
export const REVIEW_DESCRIPTION_MAX = 60;

/** Descrição digitada na revisão: sem espaços nas pontas e no limite; vazia vira `null` (fica o padrão). */
export const reviewDescription = (text: string | undefined): string | null => {
  const trimmed = (text ?? '').trim().slice(0, REVIEW_DESCRIPTION_MAX).trim();
  return trimmed === '' ? null : trimmed;
};

/** O que o lançamento vai ter de descrição se ninguém escrever: o estabelecimento sugerido ou o texto do banco. */
export const defaultDescription = (item: ReviewItem, merchants: readonly Merchant[]): string =>
  merchants.find((m) => m.id === item.merchantId)?.name ?? item.bankText;

/** "Sugestão: Padaria Bom Grão · Alimentação"; sem sugestão, o que falta escolher. */
export const suggestionText = (
  item: ReviewItem,
  merchants: readonly Merchant[],
  categories: readonly Category[],
): string => {
  const category = categories.find((c) => c.id === item.categoryId);
  if (!category) return 'Sem sugestão: escolha a categoria';
  const merchant = merchants.find((m) => m.id === item.merchantId);
  const origin = item.suggestion === 'HISTORY' ? ' (como da última vez)' : '';
  return merchant
    ? `Sugestão: ${merchant.name} · ${category.name}${origin}`
    : `Sugestão: ${category.name}${origin}`;
};

/** "3 para revisar" para o aviso do Início. */
export const pendingLabel = (count: number): string =>
  count === 1 ? '1 compra para revisar' : `${count} compras para revisar`;

/** Arquivo escolhido no celular. */
export type ImportFile = {
  readonly uri: string;
  readonly name: string;
  readonly mimeType: string | null;
  /** Bytes; `null` quando o sistema não informa. */
  readonly size: number | null;
};

export const IMPORT_MAX_BYTES = 2 * 1024 * 1024;

export type StatementFormat = 'CSV' | 'XLSX' | 'OFX';

/** Colunas da planilha (a partir de 0). */
export type ColumnMapping = {
  readonly date: number;
  readonly description: number;
  readonly amount: number;
};

export type ColumnRole = keyof ColumnMapping;

export const COLUMN_ROLE_LABELS: Readonly<Record<ColumnRole, string>> = {
  date: 'Data',
  description: 'Descrição',
  amount: 'Valor',
};

/** Como a API leu o arquivo: colunas, primeiras linhas e as colunas reconhecidas (nulo se não deu). */
export type ImportPreview = {
  readonly format: StatementFormat;
  readonly columns: readonly string[];
  readonly sample: readonly (readonly string[])[];
  readonly mapping: ColumnMapping | null;
  readonly rows: number;
};

/** Resumo da importação: `added` entraram na fila, `repeated` já tinham vindo, `skipped` ficaram de fora. */
export type ImportResult = {
  readonly format: StatementFormat;
  readonly read: number;
  readonly added: number;
  readonly repeated: number;
  readonly duplicates: number;
  readonly skipped: number;
};

/** Planilha sem colunas reconhecidas precisa que o usuário escolha; OFX nunca precisa. */
export const needsMapping = (preview: ImportPreview): boolean =>
  preview.format !== 'OFX' && preview.mapping === null;

/** "Coluna (ex.: primeiro valor)" para escolher a coluna. */
export const columnOption = (preview: ImportPreview, index: number): string => {
  const name = preview.columns[index] ?? `Coluna ${index + 1}`;
  const example = preview.sample.map((row) => row[index] ?? '').find((cell) => cell.trim() !== '');
  return example ? `${name} (ex.: ${example})` : name;
};

/** Erro de colunas escolhidas: todas escolhidas e diferentes. */
export const mappingError = (mapping: Partial<ColumnMapping>): string | null => {
  const chosen = [mapping.date, mapping.description, mapping.amount];
  if (chosen.some((c) => c === undefined))
    return 'Escolha a coluna da data, da descrição e do valor.';
  if (new Set(chosen).size < 3)
    return 'Escolha colunas diferentes para a data, a descrição e o valor.';
  return null;
};

const plural = (count: number, one: string, many: string): string =>
  `${count} ${count === 1 ? one : many}`;

/** "12 compras para revisar · 2 parecem repetidas · 3 já tinham vindo · 4 linhas ignoradas". */
export const importSummary = (result: ImportResult): string => {
  if (result.read === 0) return 'Nenhuma compra encontrada no arquivo.';
  const parts = [
    result.added === 0
      ? 'Nenhuma compra nova'
      : plural(result.added, 'compra para revisar', 'compras para revisar'),
  ];
  if (result.duplicates > 0) {
    parts.push(plural(result.duplicates, 'parece repetida', 'parecem repetidas'));
  }
  if (result.repeated > 0)
    parts.push(`${result.repeated} já tinha${result.repeated === 1 ? '' : 'm'} vindo`);
  if (result.skipped > 0) parts.push(plural(result.skipped, 'linha ignorada', 'linhas ignoradas'));
  return parts.join(' · ');
};
