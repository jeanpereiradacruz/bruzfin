import { isoDate, Money, type Transaction } from '@bruzfin/core';
import { act, fireEvent, screen } from '@testing-library/react-native';
import { renderRouter } from 'expo-router/testing-library';
import { createFakeDependencies, testChecking } from '../test/fakeDependencies';

let mockFake = createFakeDependencies('success', { signedIn: true });
jest.mock('../composition/dependencies', () => ({
  createAppDependencies: () => mockFake.dependencies,
}));
jest.mock('expo-font', () => ({ useFonts: () => [true, null] }));
jest.mock('../infrastructure/security/useScreenCaptureProtection', () => ({
  useScreenCaptureProtection: () => {},
}));

const bread: Transaction = {
  id: 'tx-bread',
  accountId: testChecking.id,
  direction: 'OUT',
  amount: Money.fromCents(1290),
  description: 'Padaria',
  merchantId: null,
  categoryId: 'cat-food',
  date: isoDate(new Date()),
  tags: [],
  createdByMe: true,
  shared: true,
};

const at = (hours: number, minutes: number) => {
  const d = new Date();
  d.setHours(hours, minutes, 0, 0);
  return d.getTime();
};

describe('leitura offline', () => {
  beforeEach(() => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      transactions: [bread],
    });
  });

  it('mostra "Sem conexão · atualizado…" com os dados do cache e some quando o servidor volta, recarregando', async () => {
    await renderRouter('./src/app', { initialUrl: '/' });
    expect(await screen.findByTestId('transaction-tx-bread')).toBeOnTheScreen();
    expect(screen.queryByTestId('offline-banner')).toBeNull();

    await act(async () => mockFake.connection.unreachable(at(15, 42)));
    expect(screen.getByTestId('offline-banner')).toHaveTextContent(
      /Sem conexão · atualizado hoje às 15:42/,
    );
    expect(screen.getByTestId('transaction-tx-bread')).toBeOnTheScreen();
    const calls = mockFake.summaryGateway.summary.mock.calls.length;

    await act(async () => mockFake.connection.reachable());
    expect(screen.queryByTestId('offline-banner')).toBeNull();
    expect(mockFake.summaryGateway.summary.mock.calls.length).toBeGreaterThan(calls);
  });

  it('sem conexão, o + da barra fica desabilitado', async () => {
    await renderRouter('./src/app', { initialUrl: '/' });
    await screen.findByTestId('transaction-tx-bread');
    expect(screen.getByTestId('tab-nova-compra')).toBeEnabled();

    await act(async () => mockFake.connection.unreachable(null));
    expect(screen.getByTestId('tab-nova-compra')).toBeDisabled();
    await fireEvent.press(screen.getByTestId('tab-nova-compra'));
    expect(screen.queryByText('Nova compra')).toBeNull();

    await act(async () => mockFake.connection.reachable());
    expect(screen.getByTestId('tab-nova-compra')).toBeEnabled();
  });

  it('sem conexão, lançar e excluir ficam desabilitados com explicação', async () => {
    await renderRouter('./src/app', { initialUrl: '/nova-compra?id=tx-bread' });
    expect(await screen.findByText('Editar compra')).toBeOnTheScreen();

    await act(async () => mockFake.connection.unreachable(null));

    expect(screen.getByTestId('offline-banner')).toHaveTextContent(/^Sem conexão/);
    expect(screen.getByTestId('offline-notice')).toBeOnTheScreen();
    expect(screen.getByRole('button', { name: 'Salvar alterações' })).toBeDisabled();
    expect(screen.getByTestId('transaction-delete')).toBeDisabled();
    await fireEvent.press(screen.getByRole('button', { name: 'Salvar alterações' }));
    expect(mockFake.transactionsGateway.update).not.toHaveBeenCalled();

    await act(async () => mockFake.connection.reachable());
    expect(screen.getByRole('button', { name: 'Salvar alterações' })).toBeEnabled();
  });

  it('conta: salvar desabilitado sem conexão', async () => {
    await renderRouter('./src/app', { initialUrl: `/conta?id=${testChecking.id}` });
    await screen.findByTestId('account-save');
    await act(async () => mockFake.connection.unreachable(null));

    expect(screen.getByTestId('account-save')).toBeDisabled();
    expect(screen.getByTestId('account-delete')).toBeDisabled();
    expect(screen.getByTestId('offline-notice')).toBeOnTheScreen();
  });
});
