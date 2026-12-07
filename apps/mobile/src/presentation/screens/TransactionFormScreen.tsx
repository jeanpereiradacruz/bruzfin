import {
  type Account,
  addDays,
  addTag,
  applyMerchant,
  type Category,
  categoriesFor,
  changeDirection,
  DIRECTION_LABELS,
  type Direction,
  emptyTransactionForm,
  formatBrDate,
  isoDate,
  type Merchant,
  parseBrDate,
  suggestMerchants,
  TRANSACTION_DESCRIPTION_MAX_LENGTH,
  type Transaction,
  type TransactionFormErrors,
  type TransactionFormInput,
  transactionFormOf,
} from '@bruzfin/core';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { type ReactNode, useCallback, useEffect, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, Text, TextInput, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import {
  Choice,
  DangerTextButton,
  DeleteConfirm,
  Field,
  FormError,
  FormHeader,
  formStyles,
  Input,
  PrimaryButton,
  SecondaryButton,
} from '../components/form';
import { Icon } from '../components/icons';
import { useAccounts } from '../hooks/useAccounts';
import { useCatalog } from '../hooks/useCatalog';

type Params = { id?: string; accountId?: string; direction?: string };

type Loaded =
  | { readonly status: 'loading' }
  | { readonly status: 'error'; readonly message: string }
  | { readonly status: 'ready'; readonly transaction: Transaction | null };

const DIRECTIONS: readonly Direction[] = ['OUT', 'IN'];

const title = (editing: boolean, direction: Direction) =>
  `${editing ? 'Editar' : 'Nova'} ${direction === 'OUT' ? 'compra' : 'entrada'}`;

/**
 * Lançar compra ou entrada (`/nova-compra`, opcionalmente com `accountId` e `direction`) ou corrigir um lançamento
 * (`/nova-compra?id=...`), seguindo App-NovaCompra e App-EditarCompra.
 */
export function TransactionFormScreen() {
  const router = useRouter();
  const { theme } = useUnistyles();
  const params = useLocalSearchParams<Params>();
  const { transactions } = useDependencies();
  const catalog = useCatalog();
  const accounts = useAccounts();
  const [loaded, setLoaded] = useState<Loaded>(
    params.id ? { status: 'loading' } : { status: 'ready', transaction: null },
  );
  const { id } = params;

  const load = useCallback(
    (isActive: () => boolean) => {
      if (!id) return;
      void transactions.get(id).then((result) => {
        if (!isActive()) return;
        setLoaded(
          result.ok
            ? { status: 'ready', transaction: result.value }
            : { status: 'error', message: result.error.message },
        );
      });
    },
    [id, transactions],
  );

  useEffect(() => {
    let active = true;
    load(() => active);
    return () => {
      active = false;
    };
  }, [load]);

  const retry = () => {
    if (id) setLoaded({ status: 'loading' });
    load(() => true);
    void catalog.reload();
    void accounts.reload();
  };

  const error =
    loaded.status === 'error'
      ? loaded.message
      : catalog.state.status === 'error'
        ? catalog.state.error.message
        : accounts.state.status === 'error'
          ? accounts.state.error.message
          : null;

  let body: ReactNode;
  if (error) {
    body = (
      <View style={formStyles.centered}>
        <Text accessibilityRole="alert" style={formStyles.body}>
          {error}
        </Text>
        <SecondaryButton testID="transaction-form-retry" label="Tentar de novo" onPress={retry} />
      </View>
    );
  } else if (
    loaded.status !== 'ready' ||
    catalog.state.status !== 'ready' ||
    accounts.state.status !== 'ready'
  ) {
    body = (
      <View style={formStyles.centered}>
        <ActivityIndicator color={theme.colors.brand600} accessibilityLabel="Carregando" />
      </View>
    );
  } else if (accounts.state.accounts.length === 0) {
    body = (
      <View style={formStyles.centered}>
        <Text accessibilityRole="header" style={styles.emptyTitle}>
          Cadastre uma conta primeiro
        </Text>
        <Text style={formStyles.body}>
          Todo lançamento sai de uma conta ou cartão. Cadastre a primeira na aba Contas.
        </Text>
        <PrimaryButton
          testID="transaction-form-new-account"
          label="Cadastrar conta"
          requiresConnection={false}
          onPress={() => router.replace('/conta')}
        />
      </View>
    );
  } else {
    const initialDirection: Direction = params.direction === 'IN' ? 'IN' : 'OUT';
    body = (
      <TransactionForm
        key={loaded.transaction?.id ?? 'new'}
        editing={loaded.transaction}
        initial={
          loaded.transaction
            ? transactionFormOf(loaded.transaction)
            : emptyTransactionForm(
                isoDate(new Date()),
                initialDirection,
                defaultAccount(accounts.state.accounts, params.accountId),
              )
        }
        categories={catalog.state.categories}
        merchants={catalog.state.merchants}
        accounts={accounts.state.accounts}
        onDone={() => router.back()}
        onNewCategory={() => router.push('/categoria')}
      />
    );
  }

  return (
    <View style={formStyles.container}>
      <FormHeader
        title={params.id ? 'Editar lançamento' : 'Novo lançamento'}
        backLabel="Fechar"
        backTestID="transaction-form-close"
        onBack={() => router.back()}
      />
      {body}
    </View>
  );
}

/** A conta pedida (ex.: lançar a partir da aba Contas) ou, sem pedido, a única conta existente. */
const defaultAccount = (accounts: readonly Account[], wanted?: string): string | null => {
  if (wanted && accounts.some((a) => a.id === wanted)) return wanted;
  return accounts.length === 1 ? (accounts[0]?.id ?? null) : null;
};

function TransactionForm({
  editing,
  initial,
  categories,
  merchants,
  accounts,
  onDone,
  onNewCategory,
}: {
  readonly editing: Transaction | null;
  readonly initial: TransactionFormInput;
  readonly categories: readonly Category[];
  readonly merchants: readonly Merchant[];
  readonly accounts: readonly Account[];
  readonly onDone: () => void;
  readonly onNewCategory: () => void;
}) {
  const { theme } = useUnistyles();
  const { transactions } = useDependencies();
  const [form, setForm] = useState<TransactionFormInput>(initial);
  const [errors, setErrors] = useState<TransactionFormErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [newTag, setNewTag] = useState('');
  const [tagError, setTagError] = useState<string | null>(null);
  const [typedDate, setTypedDate] = useState(formatBrDate(initial.date));
  const [suggesting, setSuggesting] = useState(false);

  const today = isoDate(new Date());
  const yesterday = addDays(today, -1);
  const out = form.direction === 'OUT';
  const options = categoriesFor(categories, form.direction);
  const suggestions = suggesting ? suggestMerchants(merchants, form.description) : [];

  const update = (patch: Partial<TransactionFormInput>, field?: keyof TransactionFormErrors) => {
    setForm((current) => ({ ...current, ...patch }));
    setError(null);
    if (field) setErrors((current) => ({ ...current, [field]: undefined }));
  };

  const pickDate = (iso: string) => {
    update({ date: iso }, 'date');
    setTypedDate(formatBrDate(iso));
  };

  const pickMerchant = (merchant: Merchant) => {
    setForm((current) => applyMerchant(current, merchant, categories));
    setErrors(({ description: _description, categoryId: _category, ...rest }) => rest);
    setSuggesting(false);
  };

  const includeTag = (typed: string) => {
    const result = addTag(form, typed);
    if (!result.ok) {
      setTagError(result.error);
      return;
    }
    setForm(result.value);
    setNewTag('');
    setTagError(null);
  };

  const save = async () => {
    if (busy) return;
    setBusy(true);
    setError(null);
    const result = await transactions.save(form, categories, editing?.id);
    setBusy(false);
    if (result.ok) {
      onDone();
      return;
    }
    setErrors('fields' in result.error ? result.error.fields : {});
    setError(result.error.message);
  };

  const remove = async () => {
    if (!editing || busy) return;
    setBusy(true);
    setError(null);
    const result = await transactions.remove(editing.id);
    setBusy(false);
    if (result.ok) {
      onDone();
      return;
    }
    setConfirmingDelete(false);
    setError(result.error.message);
  };

  return (
    <ScrollView contentContainerStyle={formStyles.content} keyboardShouldPersistTaps="handled">
      <Text accessibilityRole="header" style={styles.formTitle}>
        {title(editing !== null, form.direction)}
      </Text>

      <View style={styles.segments} accessibilityRole="radiogroup" accessibilityLabel="Tipo">
        {DIRECTIONS.map((direction) => {
          const selected = form.direction === direction;
          return (
            <Pressable
              key={direction}
              testID={`transaction-direction-${direction}`}
              accessibilityRole="radio"
              accessibilityState={{ selected, checked: selected }}
              onPress={() => {
                setForm((current) => changeDirection(current, direction, categories));
                setErrors({});
              }}
              style={[styles.segment, selected && styles.segmentSelected]}
            >
              <Text style={[styles.segmentLabel, selected && styles.segmentLabelSelected]}>
                {DIRECTION_LABELS[direction]}
              </Text>
            </Pressable>
          );
        })}
      </View>

      <Field label="Valor" error={errors.amount}>
        <View style={[styles.amountBox, errors.amount !== undefined && styles.invalid]}>
          <Text style={[styles.currency, !out && styles.positive]}>R$</Text>
          <TextInput
            testID="transaction-amount"
            accessibilityLabel="Valor"
            value={form.amount}
            keyboardType="decimal-pad"
            placeholder="0,00"
            placeholderTextColor={theme.colors.inkMuted}
            onChangeText={(amount) => update({ amount }, 'amount')}
            style={[styles.amount, !out && styles.positive]}
          />
        </View>
      </Field>

      <Field label={out ? 'Estabelecimento' : 'Origem'} error={errors.description}>
        <Input
          testID="transaction-description"
          accessibilityLabel={out ? 'Estabelecimento' : 'Origem'}
          value={form.description}
          maxLength={TRANSACTION_DESCRIPTION_MAX_LENGTH}
          placeholder={out ? 'Ex.: Supermercado Pão de Mel' : 'Ex.: Salário'}
          onChangeText={(description) => {
            // Editar o nome solta o estabelecimento cadastrado escolhido antes.
            update({ description, merchantId: null }, 'description');
            setSuggesting(true);
          }}
          invalid={errors.description !== undefined}
        />
        {suggestions.length > 0 ? (
          <View style={styles.suggestions} accessibilityLabel="Estabelecimentos cadastrados">
            {suggestions.map((merchant) => (
              <Pressable
                key={merchant.id}
                testID={`transaction-merchant-${merchant.id}`}
                accessibilityRole="button"
                accessibilityLabel={`Usar ${merchant.name}`}
                onPress={() => pickMerchant(merchant)}
                style={({ pressed }) => [styles.suggestion, pressed && styles.dimmed]}
              >
                <Icon name="plus" color={theme.colors.brand600} size={16} strokeWidth={2} />
                <Text style={styles.suggestionLabel} numberOfLines={1}>
                  {merchant.name}
                </Text>
              </Pressable>
            ))}
          </View>
        ) : null}
      </Field>

      <View style={formStyles.field} accessibilityRole="radiogroup" accessibilityLabel="Categoria">
        <Text style={formStyles.label}>Categoria</Text>
        <View style={styles.chips}>
          {options.map((category) => (
            <Choice
              key={category.id}
              testID={`transaction-category-${category.id}`}
              label={category.name}
              selected={form.categoryId === category.id}
              onPress={() => update({ categoryId: category.id }, 'categoryId')}
            />
          ))}
          <Choice
            testID="transaction-category-new"
            label="+ Nova"
            selected={false}
            onPress={onNewCategory}
          />
        </View>
        {errors.categoryId ? <Text style={styles.fieldError}>{errors.categoryId}</Text> : null}
      </View>

      <View style={formStyles.field} accessibilityRole="radiogroup" accessibilityLabel="Conta">
        <Text style={formStyles.label}>Conta</Text>
        <View style={styles.chips}>
          {accounts.map((account) => (
            <Choice
              key={account.id}
              testID={`transaction-account-${account.id}`}
              label={account.name}
              selected={form.accountId === account.id}
              onPress={() => update({ accountId: account.id }, 'accountId')}
            />
          ))}
        </View>
        {errors.accountId ? <Text style={styles.fieldError}>{errors.accountId}</Text> : null}
      </View>

      <Field label="Data" error={errors.date}>
        <View style={styles.dateRow}>
          <Choice
            testID="transaction-date-today"
            label="Hoje"
            selected={form.date === today}
            onPress={() => pickDate(today)}
          />
          <Choice
            testID="transaction-date-yesterday"
            label="Ontem"
            selected={form.date === yesterday}
            onPress={() => pickDate(yesterday)}
          />
          <TextInput
            testID="transaction-date"
            accessibilityLabel="Data (dia/mês/ano)"
            value={typedDate}
            keyboardType="numbers-and-punctuation"
            placeholder="02/11/2026"
            placeholderTextColor={theme.colors.inkMuted}
            maxLength={10}
            onChangeText={(text) => {
              setTypedDate(text);
              // Data incompleta fica inválida até a pessoa terminar de digitar.
              update({ date: parseBrDate(text) ?? text }, 'date');
            }}
            style={[styles.dateInput, errors.date !== undefined && styles.invalid]}
          />
        </View>
      </Field>

      <View style={formStyles.field}>
        <Text style={formStyles.label}>Tags</Text>
        <Text style={formStyles.hint}>
          Vêm do estabelecimento escolhido. Toque no × para remover.
        </Text>
        {form.tags.length > 0 ? (
          <View style={styles.chips}>
            {form.tags.map((tag) => (
              <Pressable
                key={tag}
                testID={`transaction-tag-${tag}`}
                accessibilityRole="button"
                accessibilityLabel={`Remover #${tag}`}
                onPress={() => update({ tags: form.tags.filter((t) => t !== tag) }, 'tags')}
                style={({ pressed }) => [styles.tag, pressed && styles.dimmed]}
              >
                <Text style={styles.tagLabel}>#{tag}</Text>
                <Icon name="close" color={theme.colors.onBrand} size={14} strokeWidth={2} />
              </Pressable>
            ))}
          </View>
        ) : null}
        <View style={styles.addTagRow}>
          <TextInput
            testID="transaction-new-tag"
            accessibilityLabel="Nova tag"
            value={newTag}
            autoCapitalize="none"
            autoCorrect={false}
            placeholder="nova-tag"
            placeholderTextColor={theme.colors.inkMuted}
            onChangeText={(text) => {
              setNewTag(text);
              setTagError(null);
            }}
            onSubmitEditing={() => includeTag(newTag)}
            style={[styles.tagInput, tagError !== null && styles.invalid]}
          />
          <Pressable
            testID="transaction-add-tag"
            accessibilityRole="button"
            accessibilityLabel="Adicionar tag"
            onPress={() => includeTag(newTag)}
            style={({ pressed }) => [styles.addTag, pressed && styles.dimmed]}
          >
            <Icon name="plus" color={theme.colors.brand600} size={18} strokeWidth={2} />
            <Text style={styles.addTagLabel}>Adicionar</Text>
          </Pressable>
        </View>
        {tagError || errors.tags ? (
          <Text style={styles.fieldError}>{tagError ?? errors.tags}</Text>
        ) : null}
      </View>

      <FormError message={error} />

      {confirmingDelete && editing ? (
        <DeleteConfirm
          testIDPrefix="transaction-delete"
          title="Excluir este lançamento?"
          busy={busy}
          confirmLabel="Excluir"
          onCancel={() => setConfirmingDelete(false)}
          onConfirm={() => void remove()}
        >
          <Text style={formStyles.hint}>
            O saldo da conta será recalculado. Isso não pode ser desfeito.
          </Text>
        </DeleteConfirm>
      ) : (
        <>
          <PrimaryButton
            testID="transaction-save"
            label={editing ? 'Salvar alterações' : out ? 'Salvar compra' : 'Salvar entrada'}
            busy={busy}
            onPress={() => void save()}
          />
          {editing ? (
            <DangerTextButton
              testID="transaction-delete"
              label={out ? 'Excluir compra' : 'Excluir entrada'}
              onPress={() => setConfirmingDelete(true)}
            />
          ) : null}
        </>
      )}
    </ScrollView>
  );
}

const styles = StyleSheet.create((theme) => ({
  emptyTitle: {
    fontFamily: theme.font('display', 700),
    fontSize: 18,
    lineHeight: 26,
    color: theme.colors.ink,
    textAlign: 'center',
  },
  formTitle: {
    fontFamily: theme.font('display', 700),
    fontSize: 22,
    lineHeight: 30,
    color: theme.colors.ink,
  },
  segments: {
    flexDirection: 'row',
    padding: 4,
    gap: 4,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
  },
  segment: {
    flex: 1,
    minHeight: 44,
    borderRadius: theme.radius.sm,
    alignItems: 'center',
    justifyContent: 'center',
  },
  segmentSelected: {
    backgroundColor: theme.colors.brand600,
  },
  segmentLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  segmentLabelSelected: {
    color: theme.colors.onBrand,
  },
  amountBox: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
    minHeight: 64,
    paddingHorizontal: theme.spacing[4],
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    backgroundColor: theme.colors.surface000,
  },
  currency: {
    fontFamily: theme.font('display', 700),
    fontSize: 20,
    color: theme.colors.inkMuted,
  },
  amount: {
    flex: 1,
    fontFamily: theme.font('display', 700),
    fontSize: 30,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  positive: {
    color: theme.colors.positive,
  },
  invalid: {
    borderColor: theme.colors.negative,
  },
  suggestions: {
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
  },
  suggestion: {
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
    paddingHorizontal: 12,
  },
  suggestionLabel: {
    flex: 1,
    fontFamily: theme.font('sans', 500),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  chips: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: theme.spacing[2],
  },
  fieldError: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.negative,
  },
  dateRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    alignItems: 'center',
    gap: theme.spacing[2],
  },
  dateInput: {
    minWidth: 130,
    minHeight: 48,
    paddingHorizontal: 12,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    backgroundColor: theme.colors.surface000,
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  tag: {
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    paddingHorizontal: 12,
    borderRadius: 999,
    backgroundColor: theme.colors.brand600,
  },
  tagLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.onBrand,
  },
  addTagRow: {
    flexDirection: 'row',
    gap: theme.spacing[2],
  },
  tagInput: {
    flex: 1,
    minHeight: 48,
    paddingHorizontal: 12,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    backgroundColor: theme.colors.surface000,
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    color: theme.colors.ink,
  },
  addTag: {
    minHeight: 48,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 4,
    paddingHorizontal: 12,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.brand600,
  },
  addTagLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.brand600,
  },
  dimmed: {
    opacity: 0.7,
  },
}));
