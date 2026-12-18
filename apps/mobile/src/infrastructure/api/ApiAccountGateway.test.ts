import { configureApiClient } from '@bruzfin/api-client';
import { Money } from '@bruzfin/core';
import { ApiAccountGateway } from './ApiAccountGateway';

const checking = {
  id: 'acc-1',
  type: 'CHECKING',
  name: 'Conta corrente',
  visibility: 'SHARED',
  ownedByMe: true,
  includeInTotal: true,
  currentBalance: '5420.18',
};

const card = {
  id: 'card-1',
  type: 'CREDIT_CARD',
  name: 'Cartão',
  visibility: 'PRIVATE',
  ownedByMe: true,
  includeInTotal: false,
  creditLimit: '5000.00',
  closingDay: 10,
  dueDay: 17,
  paymentAccountId: 'acc-1',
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

const sentInit = (fetchMock: jest.Mock): RequestInit => fetchMock.mock.calls[0]?.[1] ?? {};
const sentBody = (fetchMock: jest.Mock) => JSON.parse(String(sentInit(fetchMock).body));

describe('ApiAccountGateway', () => {
  const gateway = new ApiAccountGateway();

  it('lista e converte valores decimais em centavos', async () => {
    const fetchMock = respond(200, [checking, card]);

    const result = await gateway.list();

    expect(fetchMock.mock.calls[0]?.[0]).toBe('http://localhost:8080/api/v1/accounts');
    expect(result).toEqual({
      ok: true,
      value: [
        {
          id: 'acc-1',
          type: 'CHECKING',
          name: 'Conta corrente',
          visibility: 'SHARED',
          ownedByMe: true,
          includeInTotal: true,
          balance: Money.fromCents(542018),
          card: null,
        },
        {
          id: 'card-1',
          type: 'CREDIT_CARD',
          name: 'Cartão',
          visibility: 'PRIVATE',
          ownedByMe: true,
          includeInTotal: false,
          balance: null,
          card: {
            creditLimit: Money.fromCents(500000),
            closingDay: 10,
            dueDay: 17,
            paymentAccountId: 'acc-1',
          },
        },
      ],
    });
  });

  it('aceita os campos que não valem para o tipo vindo como null, como a API manda', async () => {
    respond(200, [
      { ...checking, creditLimit: null, closingDay: null, dueDay: null, paymentAccountId: null },
      { ...card, currentBalance: null },
      { ...card, id: 'card-2', currentBalance: null, paymentAccountId: null },
    ]);

    const result = await gateway.list();

    expect(result.ok).toBe(true);
    expect(result.ok && result.value[0]?.balance).toEqual(Money.fromCents(542018));
    expect(result.ok && result.value[0]?.card).toBeNull();
    expect(result.ok && result.value[1]?.balance).toBeNull();
    expect(result.ok && result.value[1]?.card?.closingDay).toBe(10);
    expect(result.ok && result.value[2]?.card?.paymentAccountId).toBeNull();
  });

  it('cria conta enviando o saldo como texto decimal, sem campos de cartão', async () => {
    const fetchMock = respond(201, checking);

    await gateway.create({
      type: 'CHECKING',
      name: 'Conta corrente',
      visibility: 'SHARED',
      includeInTotal: true,
      balance: Money.fromCents(-1250),
      card: null,
    });

    expect(sentInit(fetchMock).method).toBe('POST');
    expect(sentBody(fetchMock)).toEqual({
      type: 'CHECKING',
      name: 'Conta corrente',
      visibility: 'SHARED',
      includeInTotal: true,
      currentBalance: '-12.50',
    });
  });

  it('altera cartão com PUT e exclui com DELETE (204)', async () => {
    const put = respond(200, card);
    const updated = await gateway.update('card-1', {
      type: 'CREDIT_CARD',
      name: 'Cartão',
      visibility: 'PRIVATE',
      includeInTotal: false,
      balance: null,
      card: {
        creditLimit: Money.fromCents(500000),
        closingDay: 10,
        dueDay: 17,
        paymentAccountId: 'acc-1',
      },
    });
    expect(updated.ok).toBe(true);
    expect(put.mock.calls[0]?.[0]).toBe('http://localhost:8080/api/v1/accounts/card-1');
    expect(sentBody(put)).toMatchObject({ creditLimit: '5000.00', closingDay: 10, dueDay: 17 });

    const noPayer = respond(200, card);
    await gateway.update('card-1', {
      type: 'CREDIT_CARD',
      name: 'Cartão',
      visibility: 'PRIVATE',
      includeInTotal: false,
      balance: null,
      card: {
        creditLimit: Money.fromCents(500000),
        closingDay: 10,
        dueDay: 17,
        paymentAccountId: null,
      },
    });
    expect(sentBody(noPayer)).not.toHaveProperty('paymentAccountId');

    const del = respond(204);
    expect(await gateway.remove('card-1')).toEqual({ ok: true, value: undefined });
    expect(sentInit(del).method).toBe('DELETE');
  });

  it.each([
    [409, 'account.pays-a-card', 'account.pays-a-card'],
    [409, 'account.pays-someone-elses-card', 'account.pays-someone-elses-card'],
    [400, 'account.payment-account-not-shared', 'account.invalid-payment-account'],
    [403, 'account.visibility-owner-only', 'account.visibility-owner-only'],
    [404, 'account.not-found', 'account.not-found'],
    [409, 'account.household-not-ready', 'account.not-ready'],
    [500, undefined, 'account.unavailable'],
  ])('HTTP %i com code %s vira %s, com mensagem em português', async (status, code, expected) => {
    respond(status, { title: 'Erro', status, ...(code ? { code } : {}) });

    const result = await gateway.remove('acc-1');

    expect(result.ok).toBe(false);
    expect(!result.ok && result.error.code).toBe(expected);
    expect(!result.ok && result.error.message).not.toMatch(/account\./);
  });

  it('400 de validação sem code vira account.invalid; sem rede vira account.unavailable', async () => {
    respond(400, { title: 'Bad Request', status: 400 });
    const invalid = await gateway.list();
    expect(!invalid.ok && invalid.error.code).toBe('account.invalid');

    configureApiClient({
      baseUrl: 'http://localhost:8080',
      getAccessToken: () => 'token',
      fetch: (async () => {
        throw new TypeError('Network request failed');
      }) as unknown as typeof fetch,
    });
    const offline = await gateway.list();
    expect(!offline.ok && offline.error.code).toBe('account.unavailable');
  });
});
