import { configureApiClient } from '@bruzfin/api-client';
import { ApiImportGateway } from './ApiImportGateway';

const respond = (status: number, body?: unknown) => {
  const fetchMock = jest.fn(
    async (_url: string, _init?: RequestInit) =>
      new Response(body === undefined ? null : JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json' },
      }),
  );
  configureApiClient({
    baseUrl: 'http://localhost:8080',
    getAccessToken: () => 'token',
    fetch: fetchMock as unknown as typeof fetch,
  });
  return fetchMock;
};

const file = { uri: 'file:///extrato.csv', name: 'extrato.csv', mimeType: 'text/csv', size: 100 };

describe('ApiImportGateway', () => {
  const uploaded = new Blob(['OFXHEADER:100']);
  const upload = jest.fn((_file: unknown) => uploaded);
  const gateway = new ApiImportGateway(upload);

  it('lista a fila com valor em centavos e sugestão', async () => {
    respond(200, [
      {
        id: 'r1',
        accountId: 'a1',
        origin: 'FILE',
        direction: 'OUT',
        amount: '45.90',
        date: '2026-11-02',
        bankText: 'PADARIA',
        suggestion: 'NONE',
        tags: [],
        duplicate: true,
      },
    ]);
    const result = await gateway.pending();
    expect(result.ok && result.value[0]?.amount.cents).toBe(4590);
    expect(result.ok && result.value[0]?.categoryId).toBeNull();
    expect(result.ok && result.value[0]?.duplicate).toBe(true);
  });

  it('envia o arquivo em multipart, com a conta e as colunas escolhidas', async () => {
    const fetchMock = respond(200, {
      format: 'CSV',
      read: 3,
      added: 2,
      repeated: 1,
      duplicates: 0,
      skipped: 0,
    });
    const result = await gateway.importFile(file, 'acc-1', { date: 0, description: 2, amount: 1 });
    expect(result.ok && result.value.added).toBe(2);
    const [url, init] = fetchMock.mock.calls[0] ?? [];
    expect(url).toBe(
      'http://localhost:8080/api/v1/imports?accountId=acc-1&dateColumn=0&descriptionColumn=2&amountColumn=1',
    );
    expect(init?.body).toBeInstanceOf(FormData);
    expect(upload).toHaveBeenCalledWith(file);
  });

  it('arquivo que não dá para ler no celular não vira erro de conexão', async () => {
    const fetchMock = respond(200, {});
    const broken = new ApiImportGateway(() => {
      throw new Error('arquivo sumiu do cache');
    });

    expect(await broken.preview(file)).toEqual({
      ok: false,
      error: expect.objectContaining({ code: 'import.file' }),
    });
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('prévia: colunas reconhecidas viram o mapeamento; faltando uma, null', async () => {
    respond(200, {
      format: 'CSV',
      columns: ['Data', 'Histórico', 'Valor'],
      sample: [['02/11/2026', 'PADARIA', '-45,90']],
      dateColumn: 0,
      descriptionColumn: 1,
      amountColumn: 2,
      rows: 1,
    });
    const recognized = await gateway.preview(file);
    expect(recognized.ok && recognized.value.mapping).toEqual({
      date: 0,
      description: 1,
      amount: 2,
    });

    respond(200, { format: 'CSV', columns: ['Coluna 1'], sample: [], dateColumn: 0, rows: 0 });
    const partial = await gateway.preview(file);
    expect(partial.ok && partial.value.mapping).toBeNull();
  });

  it('erros da API viram erros do domínio, com a mensagem dela para arquivo', async () => {
    respond(400, {
      code: 'imports.unsupported-file',
      detail: 'Use um extrato em CSV, XLSX, XLS ou OFX.',
    });
    const unsupported = await gateway.preview(file);
    expect(!unsupported.ok && unsupported.error).toEqual({
      code: 'import.file',
      message: 'Use um extrato em CSV, XLSX, XLS ou OFX.',
    });

    respond(409, { code: 'imports.already-decided' });
    const decided = await gateway.confirm('r1');
    expect(!decided.ok && decided.error.code).toBe('import.already-decided');

    respond(400, { code: 'imports.columns-required' });
    const columns = await gateway.importFile(file, 'acc-1', null);
    expect(!columns.ok && columns.error.code).toBe('import.columns-required');
  });

  it('confirma com a categoria escolhida, adiciona vários e ignora', async () => {
    const fetchMock = respond(200, { transactionId: 't1' });
    expect((await gateway.confirm('r1', { categoryId: 'cat-1' })).ok).toBe(true);
    expect(JSON.parse(String(fetchMock.mock.calls[0]?.[1]?.body))).toEqual({ categoryId: 'cat-1' });

    respond(200, { confirmed: ['r1', 'r2'], skipped: ['r3'] });
    const bulk = await gateway.confirmAll(['r1', 'r2', 'r3']);
    expect(bulk.ok && bulk.value).toEqual({ confirmed: 2, skipped: 1 });

    respond(204);
    expect((await gateway.ignore('r1')).ok).toBe(true);
  });
});
