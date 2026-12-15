import { type ChartResult, isoDate, Money, monthOf, ok } from '@bruzfin/core';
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
const byTag: ChartResult = {
  months: [thisMonth],
  series: [
    {
      key: 'tag:mercado',
      label: '#mercado',
      kind: 'GROUP',
      values: [Money.fromCents(12000)],
      total: Money.fromCents(12000),
    },
  ],
};

const openForm = (url = '/grafico') => renderRouter('./src/app', { initialUrl: url });

describe('formulário de gráfico', () => {
  it('cria com a prévia acompanhando as opções', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    mockFake.chartsGateway.data.mockImplementation(async (config) =>
      ok(config.groupBy === 'TAG' ? byTag : { months: [thisMonth], series: [] }),
    );
    await openForm();

    expect(await screen.findByText('Novo gráfico')).toBeOnTheScreen();
    expect(await screen.findByText('Sem lançamentos neste período')).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByTestId('chart-name'), 'Gastos por tag');
    await fireEvent.press(screen.getByTestId('chart-type-BAR'));
    await fireEvent.press(screen.getByTestId('chart-group-TAG'));
    await fireEvent.press(screen.getByTestId('chart-period-THIS_YEAR'));

    expect(await screen.findByTestId('chart-preview-body')).toHaveProp(
      'accessibilityLabel',
      expect.stringContaining('Gastos por tag, Barras · '),
    );
    expect(mockFake.chartsGateway.data).toHaveBeenLastCalledWith(
      { type: 'BAR', data: 'OUT', groupBy: 'TAG', period: 'THIS_YEAR', from: null, to: null },
      'HOUSEHOLD',
    );

    await fireEvent.press(screen.getByTestId('chart-save'));
    expect(mockFake.chartsGateway.create).toHaveBeenCalledWith('Gastos por tag', {
      type: 'BAR',
      data: 'OUT',
      groupBy: 'TAG',
      period: 'THIS_YEAR',
      from: null,
      to: null,
    });
  });

  it('sem nome não salva; opções que não combinam ficam indisponíveis com explicação', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openForm();
    await screen.findByText('Novo gráfico');

    await fireEvent.press(screen.getByTestId('chart-save'));
    expect(await screen.findByText('Dê um nome ao gráfico.')).toBeOnTheScreen();
    expect(mockFake.chartsGateway.create).not.toHaveBeenCalled();

    // Rosca: Saldo fica indisponível.
    expect(screen.getByTestId('chart-data-BALANCE')).toBeDisabled();
    expect(screen.getByText('Saldo só aparece em barras ou linha.')).toBeOnTheScreen();

    // Em linha, Saldo tira o agrupamento e bloqueia os grupos.
    await fireEvent.press(screen.getByTestId('chart-type-LINE'));
    await fireEvent.press(screen.getByTestId('chart-data-BALANCE'));
    expect(screen.getByTestId('chart-group-NONE')).toBeSelected();
    expect(screen.getByTestId('chart-group-CATEGORY')).toBeDisabled();
    expect(screen.getByText('Saldo não se divide em grupos.')).toBeOnTheScreen();
    expect(screen.getByTestId('chart-type-DONUT')).toBeDisabled();
  });

  it('período personalizado escolhe os meses e avisa quando não vale', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openForm();
    await screen.findByText('Novo gráfico');

    await fireEvent.press(screen.getByTestId('chart-period-CUSTOM'));
    for (let i = 0; i < 6; i++) await fireEvent.press(screen.getByTestId('chart-to-previous'));
    expect(await screen.findByText('O mês inicial precisa vir antes do final.')).toBeOnTheScreen();
    expect(screen.getByText('Ajuste o período para ver a prévia.')).toBeOnTheScreen();
  });

  it('edita a configuração salva e exclui com confirmação', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openForm('/grafico?id=chart-bars');

    expect(await screen.findByText('Editar gráfico')).toBeOnTheScreen();
    expect(screen.getByTestId('chart-name')).toHaveProp('value', 'Entradas x saídas');
    expect(screen.getByTestId('chart-data-IN_OUT')).toBeSelected();

    await fireEvent.press(screen.getByTestId('chart-type-LINE'));
    await fireEvent.press(screen.getByTestId('chart-save'));
    expect(mockFake.chartsGateway.update).toHaveBeenCalledWith(
      'chart-bars',
      'Entradas x saídas',
      expect.objectContaining({ type: 'LINE', data: 'IN_OUT' }),
    );

    await openForm('/grafico?id=chart-donut');
    await fireEvent.press(await screen.findByTestId('chart-delete'));
    expect(screen.getByText('Excluir o gráfico “Gastos por categoria”?')).toBeOnTheScreen();
    expect(
      screen.getByText('Só o gráfico é apagado. Seus lançamentos continuam como estão.'),
    ).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('chart-delete-confirm'));
    expect(mockFake.chartsGateway.remove).toHaveBeenCalledWith('chart-donut');
  });

  it('sem conexão, salvar e excluir ficam desabilitados', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openForm('/grafico?id=chart-donut');
    await screen.findByText('Editar gráfico');

    await act(async () => mockFake.connection.unreachable(Date.now()));
    expect(screen.getByTestId('chart-save')).toBeDisabled();
    expect(screen.getByTestId('chart-delete')).toBeDisabled();
    expect(screen.getByTestId('offline-notice')).toBeOnTheScreen();
  });
});
