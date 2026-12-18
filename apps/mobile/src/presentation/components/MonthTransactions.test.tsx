import { isoDate, Money, type Transaction } from '@bruzfin/core';
import { fireEvent, screen, within } from '@testing-library/react-native';
import { renderRouter } from 'expo-router/testing-library';
import { createFakeDependencies, testCard, testChecking } from '../../test/fakeDependencies';

let mockFake = createFakeDependencies('success', { signedIn: true });
jest.mock('../../composition/dependencies', () => ({
  createAppDependencies: () => mockFake.dependencies,
}));
jest.mock('expo-font', () => ({ useFonts: () => [true, null] }));
jest.mock('../../infrastructure/security/useScreenCaptureProtection', () => ({
  useScreenCaptureProtection: () => {},
}));

const today = isoDate(new Date());

const entry = (
  id: string,
  direction: Transaction['direction'],
  cents: number,
  extra: Partial<Transaction> = {},
): Transaction => ({
  id,
  accountId: testChecking.id,
  direction,
  amount: Money.fromCents(cents),
  description: id,
  merchantId: null,
  categoryId: direction === 'OUT' ? 'cat-food' : 'cat-salary',
  date: today,
  tags: [],
  createdByMe: true,
  shared: true,
  ...extra,
});

describe('lançamentos na aba Contas', () => {
  beforeEach(() => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking, testCard],
      transactions: [
        entry('Mercado', 'OUT', 21437),
        entry('Farmácia', 'OUT', 6290, { accountId: testCard.id }),
        entry('Salário', 'IN', 850000),
      ],
    });
  });

  it('mostra as saídas do mês agrupadas por dia, com total, categoria e conta', async () => {
    await renderRouter('./src/app', { initialUrl: '/contas' });

    expect(await screen.findByText('2 lançamentos')).toBeOnTheScreen();
    expect(screen.getByTestId('accounts-transactions-total')).toHaveTextContent('▼ − R$ 277,27');
    expect(screen.getByText(/^Hoje, /)).toBeOnTheScreen();
    expect(
      screen.getByLabelText(/^Farmácia, saída − R\$ 62,90, Alimentação · Cartão da casa$/),
    ).toBeOnTheScreen();
    expect(screen.queryByTestId('transaction-Salário')).toBeNull();
  });

  it('filtra entradas e todas', async () => {
    await renderRouter('./src/app', { initialUrl: '/contas' });
    await screen.findByText('2 lançamentos');

    await fireEvent.press(screen.getByTestId('accounts-filter-IN'));
    expect(screen.getByText('1 lançamento')).toBeOnTheScreen();
    expect(screen.getByTestId('accounts-transactions-total')).toHaveTextContent('▲ + R$ 8.500,00');
    expect(
      within(screen.getByTestId('transaction-Salário')).getByText('▲ + R$ 8.500,00'),
    ).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('accounts-filter-ALL'));
    expect(screen.getByText('3 lançamentos')).toBeOnTheScreen();
    expect(screen.getByTestId('accounts-transactions-total')).toHaveTextContent(
      'Saldo R$ 8.222,73',
    );
  });

  it('tocar num lançamento abre a edição', async () => {
    await renderRouter('./src/app', { initialUrl: '/contas' });

    await fireEvent.press(await screen.findByTestId('transaction-Mercado'));
    expect(await screen.findByText('Editar compra')).toBeOnTheScreen();
  });
});
