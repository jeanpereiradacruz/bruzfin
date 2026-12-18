import {
  addMonths,
  domainError,
  err,
  isoDate,
  Money,
  monthLabel,
  monthOf,
  type Transaction,
} from '@bruzfin/core';
import { fireEvent, screen } from '@testing-library/react-native';
import { renderRouter } from 'expo-router/testing-library';
import { createFakeDependencies, testCategories, testChecking } from '../../test/fakeDependencies';

let mockFake = createFakeDependencies('success', { signedIn: true });
jest.mock('../../composition/dependencies', () => ({
  createAppDependencies: () => mockFake.dependencies,
}));
jest.mock('expo-font', () => ({ useFonts: () => [true, null] }));
jest.mock('../../infrastructure/security/useScreenCaptureProtection', () => ({
  useScreenCaptureProtection: () => {},
}));

const today = isoDate(new Date());
const thisMonth = monthOf(today);
const lastMonth = addMonths(thisMonth, -1);

const entry = (
  id: string,
  direction: Transaction['direction'],
  cents: number,
  categoryId: string,
  extra: Partial<Transaction> = {},
): Transaction => ({
  id,
  accountId: testChecking.id,
  direction,
  amount: Money.fromCents(cents),
  description: id,
  merchantId: null,
  categoryId,
  date: today,
  tags: [],
  createdByMe: true,
  shared: true,
  ...extra,
});

// Alimentação com limite de R$ 300,00: R$ 250,00 gastos = 83%, aviso dentro do app.
const categories = testCategories.map((c) =>
  c.id === 'cat-food' ? { ...c, monthlyLimit: Money.fromCents(30000) } : c,
);

const rows = [
  entry('Mercado', 'OUT', 20000, 'cat-food'),
  entry('Padaria do vizinho', 'OUT', 5000, 'cat-food', { createdByMe: false }),
  entry('Cinema', 'OUT', 4000, 'cat-fun'),
  entry('Salário', 'IN', 850000, 'cat-salary', { createdByMe: false }),
  entry('Pagamento da fatura', 'OUT', 100000, 'cat-transfer'),
  entry('Mês passado', 'OUT', 1234, 'cat-fun', { date: `${lastMonth}-15` }),
  // Cartão "Só minha": fica fora do Lar e é o único no "Só eu".
  entry('Uber', 'OUT', 3000, 'cat-fun', { shared: false }),
];

const openHome = () => renderRouter('./src/app', { initialUrl: '/' });

describe('tela Início', () => {
  it('resumo do mês do lar: saldo, entradas e saídas sem transferências, aviso de limite e últimos lançamentos', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      categories,
      transactions: rows,
    });
    await openHome();

    expect(
      await screen.findByLabelText(
        'Saldo do mês R$ 8.210,00, entradas mais R$ 8.500,00, saídas menos R$ 290,00',
      ),
    ).toBeOnTheScreen();
    expect(screen.getByText(monthLabel(thisMonth))).toBeOnTheScreen();
    expect(screen.getByTestId('home-alert-cat-food')).toHaveTextContent(
      'Alimentação chegou a 83% do limite: R$ 250,00 de R$ 300,00.',
    );
    expect(screen.getByLabelText('Alimentação, R$ 250,00, 83% do limite')).toBeOnTheScreen();
    // Só os 4 mais recentes, inclusive a transferência (ela é lançamento, só não conta nos gastos).
    expect(screen.getAllByTestId(/^transaction-/)).toHaveLength(4);
    expect(mockFake.summaryGateway.summary).toHaveBeenCalledWith(thisMonth, 'HOUSEHOLD');
  });

  it('"Só eu" mostra só as contas privadas do usuário', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      categories,
      transactions: rows,
    });
    await openHome();
    await screen.findByText('R$ 8.210,00');

    await fireEvent.press(screen.getByTestId('home-scope-MINE'));

    expect(
      await screen.findByLabelText(
        'Saldo do mês − R$ 30,00, entradas mais R$ 0,00, saídas menos R$ 30,00',
      ),
    ).toBeOnTheScreen();
    expect(screen.queryByTestId('home-alert-cat-food')).toBeNull();
    expect(screen.getByTestId('transaction-Uber')).toBeOnTheScreen();
    expect(screen.queryByTestId('transaction-Mercado')).toBeNull();
    expect(mockFake.summaryGateway.summary).toHaveBeenLastCalledWith(thisMonth, 'MINE');
  });

  it('navega para o mês anterior e não passa do mês atual', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      transactions: rows,
    });
    await openHome();
    await screen.findByText('R$ 8.210,00');
    expect(screen.getByTestId('home-month-next')).toBeDisabled();

    await fireEvent.press(screen.getByTestId('home-month-previous'));

    expect(await screen.findByText(monthLabel(lastMonth))).toBeOnTheScreen();
    expect(await screen.findByTestId('transaction-Mês passado')).toBeOnTheScreen();
    expect(screen.getByLabelText(/saídas menos R\$ 12,34$/)).toBeOnTheScreen();
    expect(screen.getByTestId('home-month-next')).toBeEnabled();
  });

  it('mês vazio convida a lançar; tocar num lançamento abre a edição', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [testChecking] });
    await openHome();

    expect(await screen.findByText('Nenhum lançamento neste mês.')).toBeOnTheScreen();
    expect(screen.getByText('Nenhum gasto neste mês.')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('home-new'));
    expect(await screen.findByText('Nova compra')).toBeOnTheScreen();
  });

  it('abre a edição ao tocar num lançamento', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      accounts: [testChecking],
      transactions: [entry('Mercado', 'OUT', 20000, 'cat-food')],
    });
    await openHome();

    await fireEvent.press(await screen.findByTestId('transaction-Mercado'));
    expect(await screen.findByText('Editar compra')).toBeOnTheScreen();
  });

  it('sem conexão, mostra o erro e tenta de novo', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, accounts: [testChecking] });
    mockFake.summaryGateway.summary.mockResolvedValueOnce(
      err(domainError('summary.unavailable', 'Não foi possível falar com o BruzFin.')),
    );
    await openHome();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Não foi possível falar com o BruzFin.',
    );
    await fireEvent.press(screen.getByTestId('home-retry'));
    expect(await screen.findByText('Nenhum lançamento neste mês.')).toBeOnTheScreen();
  });
});
