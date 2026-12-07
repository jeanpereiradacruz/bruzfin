import { configureApiClient } from '@bruzfin/api-client';
import { Money } from '@bruzfin/core';
import { ApiSummaryGateway } from './ApiSummaryGateway';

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

describe('ApiSummaryGateway', () => {
  const gateway = new ApiSummaryGateway();

  it('pede o mês e o escopo; valores em centavos, limite opcional e ícone desconhecido vira OTHER', async () => {
    const fetchMock = respond(200, {
      month: '2026-11',
      scope: 'MINE',
      income: '8500.00',
      expense: '330.00',
      balance: '8170.00',
      categories: [
        {
          categoryId: 'food',
          name: 'Alimentação',
          icon: 'FOOD',
          spent: '250.00',
          monthlyLimit: '300.00',
          limitPercent: 83,
          nearLimit: true,
          overLimit: false,
        },
        {
          categoryId: 'fun',
          name: 'Lazer',
          icon: 'ROCKET',
          spent: '80.00',
          monthlyLimit: null,
          limitPercent: null,
          nearLimit: false,
          overLimit: false,
        },
      ],
    });

    const result = await gateway.summary('2026-11', 'MINE');

    expect(String(fetchMock.mock.calls[0]?.[0])).toBe(
      'http://localhost:8080/api/v1/summary?month=2026-11&scope=MINE',
    );
    expect(result.ok && result.value.balance).toEqual(Money.fromCents(817000));
    expect(result.ok && result.value.categories[0]?.monthlyLimit).toEqual(Money.fromCents(30000));
    expect(result.ok && result.value.categories[1]).toMatchObject({
      icon: 'OTHER',
      monthlyLimit: null,
      limitPercent: null,
    });
  });

  it('lar em preparação e falhas', async () => {
    respond(409, { code: 'insights.household-not-ready' });
    const notReady = await gateway.summary('2026-11', 'HOUSEHOLD');
    expect(notReady.ok ? null : notReady.error.code).toBe('summary.not-ready');

    respond(500, {});
    const down = await gateway.summary('2026-11', 'HOUSEHOLD');
    expect(down.ok ? null : down.error.message).toMatch(/conexão/);
  });
});
