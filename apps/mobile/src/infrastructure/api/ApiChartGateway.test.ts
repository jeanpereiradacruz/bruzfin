import { configureApiClient } from '@bruzfin/api-client';
import { Money } from '@bruzfin/core';
import { ApiChartGateway } from './ApiChartGateway';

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

describe('ApiChartGateway', () => {
  const gateway = new ApiChartGateway();

  it('lista os gráficos; período sem meses vira null', async () => {
    respond(200, [
      {
        id: 'c1',
        name: 'Gastos',
        type: 'DONUT',
        data: 'OUT',
        groupBy: 'CATEGORY',
        period: 'THIS_MONTH',
      },
      {
        id: 'c2',
        name: 'Semestre',
        type: 'LINE',
        data: 'OUT',
        groupBy: 'NONE',
        period: 'CUSTOM',
        from: '2026-01',
        to: '2026-06',
      },
    ]);

    const result = await gateway.list();

    expect(result.ok && result.value[0]?.config).toEqual({
      type: 'DONUT',
      data: 'OUT',
      groupBy: 'CATEGORY',
      period: 'THIS_MONTH',
      from: null,
      to: null,
    });
    expect(result.ok && result.value[1]?.config.from).toBe('2026-01');
  });

  it('pede os números com a configuração e o filtro; valores em centavos', async () => {
    const fetchMock = respond(200, {
      months: ['2026-10', '2026-11'],
      series: [
        {
          key: 'out',
          label: 'Saídas',
          kind: 'EXPENSE',
          values: ['10.00', '214.37'],
          total: '224.37',
        },
      ],
    });

    const result = await gateway.data(
      { type: 'BAR', data: 'OUT', groupBy: 'NONE', period: 'LAST_6_MONTHS', from: null, to: null },
      'MINE',
    );

    expect(String(fetchMock.mock.calls[0]?.[0])).toBe(
      'http://localhost:8080/api/v1/charts/data?type=BAR&data=OUT&groupBy=NONE&period=LAST_6_MONTHS&scope=MINE',
    );
    expect(result.ok && result.value.series[0]?.values[1]).toEqual(Money.fromCents(21437));
    expect(result.ok && result.value.series[0]?.total).toEqual(Money.fromCents(22437));
  });

  it('período personalizado manda os meses', async () => {
    const fetchMock = respond(200, { months: ['2026-01'], series: [] });
    await gateway.data(
      {
        type: 'LINE',
        data: 'IN',
        groupBy: 'NONE',
        period: 'CUSTOM',
        from: '2026-01',
        to: '2026-01',
      },
      'HOUSEHOLD',
    );
    expect(String(fetchMock.mock.calls[0]?.[0])).toContain(
      'period=CUSTOM&from=2026-01&to=2026-01&scope=HOUSEHOLD',
    );
  });

  it('lar em preparação e falhas', async () => {
    respond(409, { code: 'insights.household-not-ready' });
    const notReady = await gateway.list();
    expect(notReady.ok ? null : notReady.error.code).toBe('chart.not-ready');

    respond(500, {});
    const down = await gateway.list();
    expect(down.ok ? null : down.error.message).toMatch(/conexão/);
  });
});
