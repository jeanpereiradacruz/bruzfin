import {
  type ChartResult,
  type ChartSeries,
  domainError,
  err,
  isoDate,
  Money,
  monthLabel,
  monthOf,
  ok,
} from '@bruzfin/core';
import { act, fireEvent, screen } from '@testing-library/react-native';
import { renderRouter } from 'expo-router/testing-library';
import { createFakeDependencies } from '../../test/fakeDependencies';

let mockFake = createFakeDependencies('success', { signedIn: true });
jest.mock('../../composition/dependencies', () => ({
  createAppDependencies: () => mockFake.dependencies,
}));
jest.mock('expo-font', () => ({ useFonts: () => [true, null] }));
jest.mock('../../infrastructure/security/useScreenCaptureProtection', () => ({
  useScreenCaptureProtection: () => {},
}));

const thisMonth = monthOf(isoDate(new Date()));

const series = (
  key: string,
  label: string,
  kind: ChartSeries['kind'],
  ...cents: number[]
): ChartSeries => ({
  key,
  label,
  kind,
  values: cents.map(Money.fromCents),
  total: Money.fromCents(cents.reduce((a, b) => a + b, 0)),
});

const byCategory: ChartResult = {
  months: [thisMonth],
  series: [series('food', 'Alimentação', 'GROUP', 30000), series('fun', 'Lazer', 'GROUP', 10000)],
};
const inOut: ChartResult = {
  months: [thisMonth],
  series: [series('in', 'Entradas', 'INCOME', 850000), series('out', 'Saídas', 'EXPENSE', 40000)],
};

const openCharts = () => renderRouter('./src/app', { initialUrl: '/graficos' });

describe('aba Gráficos', () => {
  it('mostra os gráficos na ordem, com subtítulo, legenda e descrição para o leitor de tela', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    mockFake.chartsGateway.data.mockImplementation(async (config) =>
      ok(config.type === 'DONUT' ? byCategory : inOut),
    );
    await openCharts();

    expect(await screen.findByText('Gastos por categoria')).toBeOnTheScreen();
    expect(screen.getByText(`Rosca · ${monthLabel(thisMonth)}`)).toBeOnTheScreen();
    expect(screen.getByText('Barras · últimos 6 meses')).toBeOnTheScreen();
    expect(screen.getByText('75%')).toBeOnTheScreen();
    expect(screen.getByText('▲ Entradas')).toBeOnTheScreen();
    expect(screen.getByText('▼ Saídas')).toBeOnTheScreen();
    expect(screen.getByText('+ R$ 8.500,00')).toBeOnTheScreen();
    expect(screen.getByTestId('chart-body-chart-donut')).toHaveProp(
      'accessibilityLabel',
      `Gastos por categoria, Rosca · ${monthLabel(thisMonth)}. Total R$ 400,00. Alimentação R$ 300,00, 75%; Lazer R$ 100,00, 25%.`,
    );
    expect(mockFake.chartsGateway.data).toHaveBeenCalledWith(
      expect.objectContaining({ type: 'DONUT' }),
      'HOUSEHOLD',
    );
  });

  it('Só eu vale para todos os gráficos', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openCharts();
    await screen.findByText('Gastos por categoria');
    mockFake.chartsGateway.data.mockClear();

    await fireEvent.press(screen.getByTestId('charts-scope-MINE'));

    await screen.findByText('Gastos por categoria');
    expect(mockFake.chartsGateway.data).toHaveBeenCalledTimes(2);
    expect(mockFake.chartsGateway.data.mock.calls.every(([, scope]) => scope === 'MINE')).toBe(
      true,
    );
  });

  it('sem dados no período: texto em vez de gráfico vazio', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openCharts();

    expect(await screen.findAllByText('Sem lançamentos neste período')).toHaveLength(2);
    expect(screen.queryByTestId('chart-body-chart-donut')).toBeNull();
  });

  it('um gráfico que falha não esconde os outros; lista que falha oferece tentar de novo', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    mockFake.chartsGateway.data.mockImplementation(async (config) =>
      config.type === 'DONUT'
        ? err(domainError('chart.unavailable', 'Não foi possível falar com o BruzFin.'))
        : ok(inOut),
    );
    await openCharts();

    expect(await screen.findByText('Não foi possível falar com o BruzFin.')).toBeOnTheScreen();
    expect(screen.getByTestId('chart-body-chart-bars')).toBeOnTheScreen();

    mockFake = createFakeDependencies('success', { signedIn: true });
    mockFake.chartsGateway.list.mockResolvedValueOnce(
      err(domainError('chart.unavailable', 'Sem conexão com o BruzFin.')),
    );
    await openCharts();
    expect(await screen.findByText('Sem conexão com o BruzFin.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('charts-retry'));
    expect(await screen.findByText('Gastos por categoria')).toBeOnTheScreen();
  });

  it('Novo gráfico e + Criar gráfico levam ao formulário; offline ficam bloqueados', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openCharts();
    await screen.findByText('Gastos por categoria');

    await act(async () => mockFake.connection.unreachable(Date.now()));
    expect(screen.getByTestId('charts-new')).toBeDisabled();
    expect(screen.getByTestId('charts-create')).toBeDisabled();
    expect(screen.getByTestId('chart-edit-chart-donut')).toBeDisabled();

    await act(async () => mockFake.connection.reachable());
    await fireEvent.press(screen.getByTestId('charts-create'));
    expect(await screen.findByTestId('chart-save')).toHaveProp(
      'accessibilityLabel',
      'Criar gráfico',
    );
  });
});
