import { configureApiClient } from '@bruzfin/api-client';
import { Money } from '@bruzfin/core';
import { ApiCatalogGateway } from './ApiCatalogGateway';

const food = {
  id: 'c1',
  name: 'Alimentação',
  kind: 'EXPENSE',
  icon: 'FOOD',
  monthlyLimit: '1200.00',
  merchantCount: 3,
};
const salary = {
  ...food,
  id: 'c2',
  name: 'Salário',
  kind: 'INCOME',
  icon: 'WALLET',
  monthlyLimit: null,
};
const bakery = {
  id: 'm1',
  name: 'Padaria',
  statementName: null,
  categoryId: 'c1',
  tags: ['padaria'],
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
const sentBody = (fetchMock: jest.Mock) => JSON.parse(String(sent(fetchMock).init.body));

describe('ApiCatalogGateway', () => {
  const gateway = new ApiCatalogGateway();

  it('lista categorias com limite em centavos; null vira sem limite', async () => {
    const fetchMock = respond(200, [food, salary]);

    const result = await gateway.listCategories();

    expect(sent(fetchMock).url).toBe('http://localhost:8080/api/v1/categories');
    expect(result).toEqual({
      ok: true,
      value: [
        { ...food, kind: 'EXPENSE', icon: 'FOOD', monthlyLimit: Money.fromCents(120000) },
        { ...salary, kind: 'INCOME', icon: 'WALLET', monthlyLimit: null },
      ],
    });
  });

  it('cria categoria enviando o limite como texto decimal, sem o campo quando não há limite', async () => {
    const withLimit = respond(201, food);
    await gateway.createCategory({
      name: 'Alimentação',
      kind: 'EXPENSE',
      icon: 'FOOD',
      monthlyLimit: Money.fromCents(120000),
    });
    expect(sentBody(withLimit)).toEqual({
      name: 'Alimentação',
      kind: 'EXPENSE',
      icon: 'FOOD',
      monthlyLimit: '1200.00',
    });

    const without = respond(200, salary);
    await gateway.updateCategory('c2', {
      name: 'Salário',
      kind: 'INCOME',
      icon: 'WALLET',
      monthlyLimit: null,
    });
    expect(sent(without).url).toBe('http://localhost:8080/api/v1/categories/c2');
    expect(sentBody(without)).toEqual({ name: 'Salário', kind: 'INCOME', icon: 'WALLET' });
  });

  it('exclui categoria com o destino na query', async () => {
    const fetchMock = respond(204);

    expect(await gateway.removeCategory('c1', 'c9')).toEqual({ ok: true, value: undefined });
    expect(sent(fetchMock).url).toBe('http://localhost:8080/api/v1/categories/c1?moveTo=c9');
    expect(sent(fetchMock).init.method).toBe('DELETE');
  });

  it('estabelecimentos: statementName null vira null e o pedido leva tags e extrato', async () => {
    respond(200, [bakery]);
    expect(await gateway.listMerchants()).toEqual({ ok: true, value: [bakery] });

    const fetchMock = respond(201, { ...bakery, statementName: 'PADARIA' });
    const created = await gateway.createMerchant({
      name: 'Padaria',
      statementName: 'PADARIA',
      categoryId: 'c1',
      tags: ['padaria'],
    });
    expect(created.ok && created.value.statementName).toBe('PADARIA');
    expect(sentBody(fetchMock)).toEqual({
      name: 'Padaria',
      statementName: 'PADARIA',
      categoryId: 'c1',
      tags: ['padaria'],
    });
  });

  it('tags: lista, cria, renomeia e exclui', async () => {
    respond(200, [{ id: 't1', name: 'mercado', usage: 14 }]);
    expect(await gateway.listTags()).toEqual({
      ok: true,
      value: [{ id: 't1', name: 'mercado', usage: 14 }],
    });

    const create = respond(201, { id: 't2', name: 'cafe', usage: 0 });
    await gateway.createTag('cafe');
    expect(sentBody(create)).toEqual({ name: 'cafe' });

    const rename = respond(200, { id: 't2', name: 'cafe-da-manha', usage: 0 });
    await gateway.renameTag('t2', 'cafe-da-manha');
    expect(sent(rename).url).toBe('http://localhost:8080/api/v1/tags/t2');

    const remove = respond(204);
    expect((await gateway.removeTag('t2')).ok).toBe(true);
    expect(sent(remove).init.method).toBe('DELETE');
  });

  it.each([
    [
      409,
      'catalog.category-kind-in-use',
      'catalog.invalid',
      'Esta categoria já tem lançamentos, então o tipo dela não pode mudar. Crie outra categoria.',
    ],
    [
      409,
      'catalog.merchant-name-taken',
      'catalog.name-taken',
      'Já existe um estabelecimento com esse nome.',
    ],
    [
      409,
      'catalog.statement-name-taken',
      'catalog.name-taken',
      'Outro estabelecimento já usa esse nome no extrato.',
    ],
    [
      409,
      'catalog.last-category-of-kind',
      'catalog.last-category-of-kind',
      'Esta é a única categoria deste tipo. Crie outra antes de excluir ou mudar o tipo.',
    ],
    [409, 'catalog.household-not-ready', 'catalog.not-ready', undefined],
    [404, 'catalog.tag-not-found', 'catalog.not-found', undefined],
    [409, 'catalog.too-many-tags', 'catalog.too-many', 'O lar chegou ao limite de 500 tags.'],
    [400, undefined, 'catalog.invalid', undefined],
    [500, undefined, 'catalog.unavailable', undefined],
  ])('HTTP %i com code %p vira %p', async (status, apiCode, code, message) => {
    respond(status, apiCode ? { code: apiCode } : {});

    const result = await gateway.createMerchant({
      name: 'x',
      statementName: null,
      categoryId: 'c1',
      tags: [],
    });

    expect(result.ok).toBe(false);
    expect(!result.ok && result.error.code).toBe(code);
    if (message) expect(!result.ok && result.error.message).toBe(message);
  });

  it('falha de rede vira indisponível', async () => {
    configureApiClient({
      baseUrl: 'http://localhost:8080',
      getAccessToken: () => 'token',
      fetch: (async () => {
        throw new TypeError('Network request failed');
      }) as unknown as typeof fetch,
    });

    const result = await gateway.listTags();

    expect(!result.ok && result.error.code).toBe('catalog.unavailable');
  });
});
