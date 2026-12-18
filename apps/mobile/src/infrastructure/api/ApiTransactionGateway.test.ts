import { configureApiClient } from '@bruzfin/api-client';
import { Money } from '@bruzfin/core';
import { ApiTransactionGateway } from './ApiTransactionGateway';

const purchase = {
  id: 't1',
  accountId: 'acc',
  direction: 'OUT',
  amount: '214.37',
  description: 'Supermercado',
  merchantId: null,
  categoryId: 'food',
  date: '2026-11-02',
  tags: ['mercado'],
  createdByMe: true,
  shared: true,
};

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

const sent = (fetchMock: jest.Mock): { url: string; init: RequestInit } => ({
  url: String(fetchMock.mock.calls[0]?.[0]),
  init: fetchMock.mock.calls[0]?.[1] ?? {},
});

const draft = {
  accountId: 'acc',
  direction: 'OUT' as const,
  amount: Money.fromCents(21437),
  description: 'Supermercado',
  merchantId: null,
  categoryId: 'food',
  date: '2026-11-02',
  tags: ['mercado'],
};

describe('ApiTransactionGateway', () => {
  const gateway = new ApiTransactionGateway();

  it('lista o mês com filtros; valor em centavos e estabelecimento null', async () => {
    const fetchMock = respond(200, [purchase]);

    const result = await gateway.list({ month: '2026-11', accountId: 'acc', direction: 'OUT' });

    expect(sent(fetchMock).url).toBe(
      'http://localhost:8080/api/v1/transactions?month=2026-11&accountId=acc&direction=OUT',
    );
    expect(result.ok && result.value[0]).toEqual({
      ...purchase,
      amount: Money.fromCents(21437),
      merchantId: null,
    });
  });

  it('cria com o valor em texto decimal e sem estabelecimento quando não há', async () => {
    const fetchMock = respond(201, purchase);

    const result = await gateway.create(draft);

    expect(result.ok).toBe(true);
    expect(sent(fetchMock).init.method).toBe('POST');
    expect(JSON.parse(String(sent(fetchMock).init.body))).toEqual({
      accountId: 'acc',
      direction: 'OUT',
      amount: '214.37',
      description: 'Supermercado',
      categoryId: 'food',
      date: '2026-11-02',
      tags: ['mercado'],
    });
  });

  it('atualiza e exclui', async () => {
    let fetchMock = respond(200, { ...purchase, merchantId: 'm1' });
    const updated = await gateway.update('t1', { ...draft, merchantId: 'm1' });
    expect(updated.ok && updated.value.merchantId).toBe('m1');
    expect(sent(fetchMock).init.method).toBe('PUT');

    fetchMock = respond(204);
    expect(await gateway.remove('t1')).toEqual({ ok: true, value: undefined });
    expect(sent(fetchMock).url).toBe('http://localhost:8080/api/v1/transactions/t1');
  });

  it.each([
    [404, 'transaction.account-not-found', 'transaction.not-found', /conta não existe mais/],
    [400, 'transaction.category-does-not-match', 'transaction.invalid', /categoria de saída/],
    [409, 'transaction.too-many-household-tags', 'transaction.too-many-tags', /500 tags/],
    [409, 'transaction.household-not-ready', 'transaction.not-ready', /preparado/],
    [500, 'outra-coisa', 'transaction.unavailable', /conexão/],
  ])('erro %s %s vira %s', async (status, apiCode, code, message) => {
    respond(status, { code: apiCode });
    const result = await gateway.get('t1');
    expect(result.ok ? null : result.error.code).toBe(code);
    expect(result.ok ? '' : result.error.message).toMatch(message);
  });

  it('400 sem code e falha de rede', async () => {
    respond(400, { title: 'Bad Request' });
    expect((await gateway.get('t1')).ok ? null : 'x').toBe('x');
    configureApiClient({
      baseUrl: 'http://localhost:8080',
      getAccessToken: () => 'token',
      fetch: jest.fn(async () => {
        throw new Error('offline');
      }) as unknown as typeof fetch,
    });
    const offline = await gateway.list({ month: '2026-11' });
    expect(offline.ok ? null : offline.error.code).toBe('transaction.unavailable');
  });
});
