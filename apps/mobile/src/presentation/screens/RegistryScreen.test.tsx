import { Money } from '@bruzfin/core';
import { act, fireEvent, screen, waitFor } from '@testing-library/react-native';
import { renderRouter } from 'expo-router/testing-library';
import { createFakeDependencies, testCategories } from '../../test/fakeDependencies';
import { categoryMeta, merchantMeta, UNDO_TIMEOUT_MS } from './RegistryScreen';

let mockFake = createFakeDependencies('success', { signedIn: true });
jest.mock('../../composition/dependencies', () => ({
  createAppDependencies: () => mockFake.dependencies,
}));
jest.mock('expo-font', () => ({ useFonts: () => [true, null] }));
jest.mock('../../infrastructure/security/useScreenCaptureProtection', () => ({
  useScreenCaptureProtection: () => {},
}));

const openRegistry = () => renderRouter('./src/app', { initialUrl: '/cadastros' });

const bakery = {
  id: 'merchant-bakery',
  name: 'Padaria Bom Grão',
  statementName: 'PADARIA BOM GRAO',
  categoryId: 'cat-food',
  tags: ['padaria'],
};

describe('textos de apoio', () => {
  it('categoria com e sem limite; estabelecimento com categoria e tags', () => {
    const food = testCategories[0];
    if (!food) throw new Error('sem categoria');
    expect(categoryMeta({ ...food, merchantCount: 2 })).toBe('2 estabelecimentos');
    expect(categoryMeta({ ...food, merchantCount: 1, monthlyLimit: Money.fromCents(120000) })).toBe(
      '1 estabelecimento · limite R$ 1.200,00',
    );
    expect(merchantMeta(bakery, testCategories)).toBe('Alimentação · #padaria');
    expect(merchantMeta({ ...bakery, tags: [], categoryId: 'x' }, testCategories)).toBe(
      'Sem categoria',
    );
  });
});

describe('aba Cadastros · categorias', () => {
  beforeEach(() => {
    mockFake = createFakeDependencies('success', { signedIn: true });
  });

  it('lista as categorias por tipo e cria uma nova com limite mensal', async () => {
    await openRegistry();

    expect(await screen.findByText('▼ Saídas')).toBeOnTheScreen();
    expect(screen.getByText('▲ Entradas')).toBeOnTheScreen();
    expect(screen.getByText('Não conta nos gastos')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Nova categoria' }));
    expect(await screen.findByText('Nova categoria')).toBeOnTheScreen();
    await fireEvent.changeText(screen.getByTestId('category-name'), ' Pets ');
    await fireEvent.press(screen.getByTestId('category-icon-FUN'));
    await fireEvent.changeText(screen.getByTestId('category-limit'), '300,00');
    await fireEvent.press(screen.getByRole('button', { name: 'Criar categoria' }));

    expect(mockFake.catalogGateway.createCategory).toHaveBeenCalledWith({
      name: 'Pets',
      kind: 'EXPENSE',
      icon: 'FUN',
      monthlyLimit: Money.fromCents(30000),
    });
    expect(
      await screen.findByLabelText('Pets, Nenhum estabelecimento · limite R$ 300,00'),
    ).toBeOnTheScreen();
  });

  it('categoria de entrada não tem campo de limite; nome repetido mostra o erro da API', async () => {
    await openRegistry();
    await fireEvent.press(await screen.findByRole('button', { name: 'Nova categoria' }));
    await fireEvent.changeText(await screen.findByTestId('category-name'), 'salário');
    await fireEvent.press(screen.getByTestId('category-kind-INCOME'));

    expect(screen.queryByTestId('category-limit')).toBeNull();
    await fireEvent.press(screen.getByRole('button', { name: 'Criar categoria' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Já existe uma categoria com esse nome.',
    );
  });

  it('excluir pede a categoria de destino e move os estabelecimentos', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, merchants: [bakery] });
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('category-cat-food'));
    expect(await screen.findByText('Editar categoria')).toBeOnTheScreen();
    expect(screen.getByText('1 estabelecimento')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('category-delete'));
    expect(screen.queryByTestId('category-move-to-cat-salary')).toBeNull();
    await fireEvent.press(screen.getByRole('button', { name: 'Excluir categoria' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(/Escolha para qual categoria/);
    expect(mockFake.catalogGateway.removeCategory).not.toHaveBeenCalled();

    await fireEvent.press(screen.getByTestId('category-move-to-cat-fun'));
    await fireEvent.press(screen.getByRole('button', { name: 'Excluir categoria' }));

    expect(mockFake.catalogGateway.removeCategory).toHaveBeenCalledWith('cat-food', 'cat-fun');
    expect(await screen.findByLabelText('Lazer, 1 estabelecimento')).toBeOnTheScreen();
    expect(screen.queryByTestId('category-cat-food')).toBeNull();
  });

  it('a única categoria do tipo não tem botão de excluir', async () => {
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('category-cat-transfer'));

    expect(
      await screen.findByText('É a única categoria deste tipo, então não pode ser excluída.'),
    ).toBeOnTheScreen();
    expect(screen.queryByTestId('category-delete')).toBeNull();
  });

  it('erro ao carregar mostra a mensagem e tenta de novo', async () => {
    mockFake.catalogGateway.listCategories.mockResolvedValueOnce(
      mockFake.catalogError('catalog.unavailable', 'Sem conexão.'),
    );
    await openRegistry();

    expect(await screen.findByRole('alert')).toHaveTextContent('Sem conexão.');
    await fireEvent.press(screen.getByTestId('registry-retry'));
    expect(await screen.findByText('▼ Saídas')).toBeOnTheScreen();
  });
});

describe('aba Cadastros · estabelecimentos', () => {
  it('cria com nome no extrato, categoria, tag digitada e tag sugerida', async () => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      tags: [{ id: 'tag-essencial', name: 'essencial', usage: 0 }],
    });
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('registry-section-merchants'));
    await fireEvent.press(await screen.findByTestId('merchants-add-first'));

    await fireEvent.changeText(
      await screen.findByTestId('merchant-name'),
      'Supermercado Pão de Mel',
    );
    await fireEvent.changeText(
      screen.getByTestId('merchant-statement-name'),
      'SUPERMERC PAO DE MEL',
    );
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar estabelecimento' }));
    expect(await screen.findByText('Escolha a categoria.')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('merchant-category-cat-food'));
    await fireEvent.changeText(screen.getByTestId('merchant-new-tag'), '#Mercado do Mês');
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar tag' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar #essencial' }));
    expect(screen.getByRole('button', { name: 'Remover #mercado-do-mes' })).toBeOnTheScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar estabelecimento' }));

    expect(mockFake.catalogGateway.createMerchant).toHaveBeenCalledWith({
      name: 'Supermercado Pão de Mel',
      statementName: 'SUPERMERC PAO DE MEL',
      categoryId: 'cat-food',
      tags: ['essencial', 'mercado-do-mes'],
    });
    expect(
      await screen.findByLabelText(
        'Supermercado Pão de Mel, Alimentação · #essencial #mercado-do-mes',
      ),
    ).toBeOnTheScreen();
  });

  it('tag inválida é explicada e não entra', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true });
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('registry-section-merchants'));
    await fireEvent.press(await screen.findByTestId('merchants-add-first'));
    await fireEvent.changeText(await screen.findByTestId('merchant-new-tag'), '!!!');
    await fireEvent.press(screen.getByRole('button', { name: 'Adicionar tag' }));

    expect(screen.getByText('Use até 30 letras sem acento, números e hífens.')).toBeOnTheScreen();
  });

  it('edita trocando a categoria e tirando a tag; exclui com confirmação', async () => {
    mockFake = createFakeDependencies('success', { signedIn: true, merchants: [bakery] });
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('registry-section-merchants'));
    await fireEvent.press(await screen.findByTestId('merchant-merchant-bakery'));

    expect(await screen.findByDisplayValue('PADARIA BOM GRAO')).toBeOnTheScreen();
    await fireEvent.press(screen.getByTestId('merchant-category-cat-fun'));
    await fireEvent.press(screen.getByRole('button', { name: 'Remover #padaria' }));
    await fireEvent.press(screen.getByRole('button', { name: 'Salvar alterações' }));
    expect(mockFake.catalogGateway.updateMerchant).toHaveBeenCalledWith('merchant-bakery', {
      name: 'Padaria Bom Grão',
      statementName: 'PADARIA BOM GRAO',
      categoryId: 'cat-fun',
      tags: [],
    });

    await fireEvent.press(await screen.findByTestId('merchant-merchant-bakery'));
    await fireEvent.press(await screen.findByTestId('merchant-delete'));
    await fireEvent.press(screen.getByRole('button', { name: 'Excluir estabelecimento' }));
    expect(mockFake.catalogGateway.removeMerchant).toHaveBeenCalledWith('merchant-bakery');
    expect(await screen.findByTestId('merchants-add-first')).toBeOnTheScreen();
  });
});

describe('aba Cadastros · tags', () => {
  beforeEach(() => {
    mockFake = createFakeDependencies('success', {
      signedIn: true,
      merchants: [bakery],
      tags: [{ id: 'tag-padaria', name: 'padaria', usage: 0 }],
    });
  });

  it('cria e renomeia na própria linha, com o nome normalizado', async () => {
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('registry-section-tags'));
    expect(await screen.findByText('1 uso')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Nova tag' }));
    await fireEvent.changeText(screen.getByTestId('tag-new-input'), 'Fim de Semana');
    await fireEvent.press(screen.getByTestId('tag-new-save'));
    expect(mockFake.catalogGateway.createTag).toHaveBeenCalledWith('fim-de-semana');
    expect(await screen.findByText('#fim-de-semana')).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('button', { name: 'Renomear #padaria' }));
    await fireEvent.changeText(screen.getByTestId('tag-edit-tag-padaria-input'), 'pão');
    await fireEvent.press(screen.getByTestId('tag-edit-tag-padaria-save'));
    expect(mockFake.catalogGateway.renameTag).toHaveBeenCalledWith('tag-padaria', 'pao');
    expect(await screen.findByText('#pao')).toBeOnTheScreen();
  });

  it('nome repetido mostra o erro no campo', async () => {
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('registry-section-tags'));
    await fireEvent.press(await screen.findByRole('button', { name: 'Nova tag' }));
    await fireEvent.changeText(screen.getByTestId('tag-new-input'), '#Padaria');
    await fireEvent.press(screen.getByTestId('tag-new-save'));

    expect(await screen.findByText('Já existe uma tag com esse nome.')).toBeOnTheScreen();
  });

  it('excluir esconde a tag e "Desfazer" traz de volta sem chamar a API', async () => {
    await openRegistry();
    await fireEvent.press(await screen.findByTestId('registry-section-tags'));
    await fireEvent.press(await screen.findByRole('button', { name: 'Excluir #padaria' }));

    expect(
      screen.getByText('Tag excluída. Ela saiu dos estabelecimentos e lançamentos.'),
    ).toBeOnTheScreen();
    expect(screen.queryByText('#padaria')).toBeNull();
    await fireEvent.press(screen.getByTestId('tag-undo'));

    expect(screen.getByText('#padaria')).toBeOnTheScreen();
    expect(mockFake.catalogGateway.removeTag).not.toHaveBeenCalled();
  });

  it('sem desfazer, a exclusão vai para a API depois do prazo', async () => {
    jest.useFakeTimers();
    try {
      await openRegistry();
      await fireEvent.press(await screen.findByTestId('registry-section-tags'));
      await fireEvent.press(await screen.findByRole('button', { name: 'Excluir #padaria' }));
      expect(mockFake.catalogGateway.removeTag).not.toHaveBeenCalled();

      await act(async () => {
        jest.advanceTimersByTime(UNDO_TIMEOUT_MS);
      });

      await waitFor(() =>
        expect(mockFake.catalogGateway.removeTag).toHaveBeenCalledWith('tag-padaria'),
      );
      expect(mockFake.merchantRows[0]?.tags).toEqual([]);
    } finally {
      jest.useRealTimers();
    }
  });
});
