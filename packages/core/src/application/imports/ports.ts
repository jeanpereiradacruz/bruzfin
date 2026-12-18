import type {
  ColumnMapping,
  ImportFile,
  ImportPreview,
  ImportResult,
  ReviewItem,
} from '../../domain/imports/review';
import type { DomainError } from '../../shared/domain-error';
import type { Result } from '../../shared/result';

export type ImportErrorCode =
  /** O lar automático ainda está sendo criado. */
  | 'import.not-ready'
  /** O item já saiu da fila, ou a conta não existe mais. */
  | 'import.not-found'
  /** Outro membro do lar já adicionou ou ignorou. */
  | 'import.already-decided'
  | 'import.category-required'
  /** Os lançamentos recusaram (ex.: categoria excluída). */
  | 'import.rejected'
  /** Arquivo vazio, grande, ilegível ou de outro formato. */
  | 'import.file'
  /** A planilha não tem cabeçalho reconhecível: escolha as colunas. */
  | 'import.columns-required'
  /** Sem internet, API fora do ar ou resposta inesperada. */
  | 'import.unavailable';
export type ImportError = DomainError<ImportErrorCode>;

/** Correções ao adicionar; o que ficar de fora mantém a sugestão. */
export type ReviewChanges = {
  readonly categoryId?: string;
  readonly merchantId?: string;
  readonly tags?: readonly string[];
  /** O que foi a compra, nas palavras de quem revisa; vazio fica com o padrão da API. */
  readonly description?: string;
};

/** Porta para a importação (`/api/v1/imports`) e a fila "Para revisar" (`/api/v1/review`). */
export interface ImportGateway {
  pending(): Promise<Result<readonly ReviewItem[], ImportError>>;
  confirm(id: string, changes?: ReviewChanges): Promise<Result<void, ImportError>>;
  /** Adiciona vários com a sugestão; devolve os que ficaram na fila. */
  confirmAll(
    ids: readonly string[],
  ): Promise<Result<{ readonly confirmed: number; readonly skipped: number }, ImportError>>;
  ignore(id: string): Promise<Result<void, ImportError>>;
  preview(file: ImportFile): Promise<Result<ImportPreview, ImportError>>;
  importFile(
    file: ImportFile,
    accountId: string,
    mapping: ColumnMapping | null,
  ): Promise<Result<ImportResult, ImportError>>;
}
