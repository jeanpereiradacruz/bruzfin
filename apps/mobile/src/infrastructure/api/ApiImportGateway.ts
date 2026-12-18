import {
  confirmReviewItem,
  confirmReviewItems,
  type ImportPreview as ImportPreviewDto,
  type ImportResult as ImportResultDto,
  ignoreReviewItem,
  importStatement,
  listReview,
  previewImport,
  type ReviewBulkResult,
  type ReviewItem as ReviewItemDto,
} from '@bruzfin/api-client';
import {
  type ColumnMapping,
  domainError,
  err,
  type ImportError,
  type ImportFile,
  type ImportGateway,
  type ImportPreview,
  type ImportResult,
  Money,
  ok,
  type Result,
  type ReviewChanges,
  type ReviewItem,
} from '@bruzfin/core';

const UNAVAILABLE = 'Não foi possível falar com o BruzFin. Verifique sua conexão.';

const money = (value: string): Money => {
  const parsed = Money.fromDecimalString(value);
  if (!parsed.ok) throw new Error('Valor inválido na resposta da API');
  return parsed.value;
};

export const toReviewItem = (dto: ReviewItemDto): ReviewItem => ({
  id: dto.id,
  accountId: dto.accountId,
  origin: dto.origin,
  direction: dto.direction,
  amount: money(dto.amount),
  date: dto.date,
  bankText: dto.bankText,
  suggestion: dto.suggestion,
  merchantId: dto.merchantId ?? null,
  categoryId: dto.categoryId ?? null,
  tags: dto.tags,
  duplicate: dto.duplicate,
});

export const toPreview = (dto: ImportPreviewDto): ImportPreview => ({
  format: dto.format,
  columns: dto.columns,
  sample: dto.sample,
  mapping:
    dto.dateColumn != null && dto.descriptionColumn != null && dto.amountColumn != null
      ? { date: dto.dateColumn, description: dto.descriptionColumn, amount: dto.amountColumn }
      : null,
  rows: dto.rows,
});

const FILE_PROBLEMS = new Set([
  'imports.empty-file',
  'imports.file-too-large',
  'imports.unsupported-file',
  'imports.unreadable-file',
  'imports.invalid-columns',
  'imports.too-many-items',
]);

/** Traduz o Problem Details da API; as mensagens dela já são para o usuário. */
export const importFailure = (status: number, data: unknown): ImportError => {
  const problem =
    typeof data === 'object' && data !== null ? (data as Record<string, unknown>) : {};
  const code = typeof problem.code === 'string' ? problem.code : '';
  const detail = typeof problem.detail === 'string' ? problem.detail : '';
  if (status === 413) return domainError('import.file', 'Envie um arquivo de até 2 MB.');
  if (code === 'imports.household-not-ready') {
    return domainError(
      'import.not-ready',
      'Seu lar ainda está sendo preparado. Tente de novo em instantes.',
    );
  }
  if (code === 'imports.item-not-found') {
    return domainError('import.not-found', 'Este item não está mais na fila.');
  }
  if (code === 'imports.account-not-found') {
    return domainError('import.not-found', 'Conta não encontrada.');
  }
  if (code === 'imports.already-decided') {
    return domainError(
      'import.already-decided',
      'Alguém do lar já adicionou ou ignorou este item.',
    );
  }
  if (code === 'imports.category-required') {
    return domainError('import.category-required', 'Escolha a categoria antes de adicionar.');
  }
  if (code === 'imports.entry-rejected') {
    return domainError('import.rejected', detail || 'Não foi possível adicionar o lançamento.');
  }
  if (code === 'imports.columns-required') {
    return domainError(
      'import.columns-required',
      'Diga quais colunas têm a data, a descrição e o valor.',
    );
  }
  if (FILE_PROBLEMS.has(code)) {
    return domainError('import.file', detail || 'Não foi possível ler o arquivo.');
  }
  return domainError('import.unavailable', UNAVAILABLE);
};

const unavailable = () => err(domainError('import.unavailable', UNAVAILABLE));

/** Monta a parte do FormData com o arquivo (no app: `statementUpload`). */
export type FileUpload = (file: ImportFile) => Blob;

const unreadable = () =>
  err(domainError('import.file', 'Não foi possível ler o arquivo. Escolha de novo.'));

/** Adapter do `ImportGateway` sobre o cliente gerado pelo orval. */
export class ApiImportGateway implements ImportGateway {
  constructor(private readonly upload: FileUpload) {}

  /** Erro ao ler o arquivo no celular não é falta de conexão. */
  private part(file: ImportFile): Blob | null {
    try {
      return this.upload(file);
    } catch {
      return null;
    }
  }
  async pending(): Promise<Result<readonly ReviewItem[], ImportError>> {
    try {
      const response = await listReview();
      if (response.status === 200) return ok((response.data as ReviewItemDto[]).map(toReviewItem));
      return err(importFailure(response.status, response.data));
    } catch {
      return unavailable();
    }
  }

  async confirm(id: string, changes?: ReviewChanges): Promise<Result<void, ImportError>> {
    try {
      const response = await confirmReviewItem(id, {
        ...(changes?.categoryId ? { categoryId: changes.categoryId } : {}),
        ...(changes?.merchantId ? { merchantId: changes.merchantId } : {}),
        ...(changes?.tags ? { tags: [...changes.tags] } : {}),
        ...(changes?.description ? { description: changes.description } : {}),
      });
      if (response.status === 200) return ok(undefined);
      return err(importFailure(response.status, response.data));
    } catch {
      return unavailable();
    }
  }

  async confirmAll(
    ids: readonly string[],
  ): Promise<Result<{ readonly confirmed: number; readonly skipped: number }, ImportError>> {
    try {
      const response = await confirmReviewItems({ ids: [...ids] });
      if (response.status === 200) {
        const data = response.data as ReviewBulkResult;
        return ok({ confirmed: data.confirmed.length, skipped: data.skipped.length });
      }
      return err(importFailure(response.status, response.data));
    } catch {
      return unavailable();
    }
  }

  async ignore(id: string): Promise<Result<void, ImportError>> {
    try {
      const response = await ignoreReviewItem(id);
      if (response.status === 204) return ok(undefined);
      return err(importFailure(response.status, response.data));
    } catch {
      return unavailable();
    }
  }

  async preview(file: ImportFile): Promise<Result<ImportPreview, ImportError>> {
    const part = this.part(file);
    if (!part) return unreadable();
    try {
      const response = await previewImport({ file: part });
      if (response.status === 200) return ok(toPreview(response.data as ImportPreviewDto));
      return err(importFailure(response.status, response.data));
    } catch {
      return unavailable();
    }
  }

  async importFile(
    file: ImportFile,
    accountId: string,
    mapping: ColumnMapping | null,
  ): Promise<Result<ImportResult, ImportError>> {
    const part = this.part(file);
    if (!part) return unreadable();
    try {
      const response = await importStatement(
        {
          accountId,
          ...(mapping
            ? {
                dateColumn: mapping.date,
                descriptionColumn: mapping.description,
                amountColumn: mapping.amount,
              }
            : {}),
        },
        { file: part },
      );
      if (response.status === 200) return ok(response.data as ImportResultDto);
      return err(importFailure(response.status, response.data));
    } catch {
      return unavailable();
    }
  }
}
