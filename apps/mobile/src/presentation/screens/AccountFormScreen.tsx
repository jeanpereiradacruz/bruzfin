import {
  ACCOUNT_NAME_MAX_LENGTH,
  ACCOUNT_TYPE_LABELS,
  ACCOUNT_TYPES,
  type Account,
  type AccountFormErrors,
  type AccountFormInput,
  type AccountVisibility,
  accountFormOf,
  emptyAccountForm,
  isCardType,
  paymentAccountOptions,
  VISIBILITY_LABELS,
} from '@bruzfin/core';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { type ReactNode, useState } from 'react';
import {
  ActivityIndicator,
  Pressable,
  ScrollView,
  Switch,
  Text,
  TextInput,
  type TextInputProps,
  View,
} from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import { Icon } from '../components/icons';
import { useAccounts } from '../hooks/useAccounts';

const VISIBILITY_HINTS: Record<AccountVisibility, string> = {
  SHARED: 'Todos do lar veem e podem editar.',
  PRIVATE: 'Só você vê esta conta e os lançamentos dela.',
};

/** Nova conta ou cartão (`/conta`) ou edição (`/conta?id=...`), seguindo App-ContaForm. */
export function AccountFormScreen() {
  const router = useRouter();
  const { theme } = useUnistyles();
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { state, reload } = useAccounts();

  const editing =
    state.status === 'ready' && id ? (state.accounts.find((a) => a.id === id) ?? null) : null;
  const title = id
    ? editing && isCardType(editing.type)
      ? 'Editar cartão'
      : 'Editar conta'
    : 'Nova conta ou cartão';

  let body: ReactNode = null;
  if (state.status === 'loading') {
    body = (
      <View style={styles.centered}>
        <ActivityIndicator color={theme.colors.brand600} accessibilityLabel="Carregando" />
      </View>
    );
  } else if (state.status === 'error') {
    body = (
      <View style={styles.centered}>
        <Text accessibilityRole="alert" style={styles.body}>
          {state.error.message}
        </Text>
        <Pressable
          testID="account-form-retry"
          accessibilityRole="button"
          onPress={() => void reload()}
          style={({ pressed }) => [styles.secondaryButton, pressed && styles.dimmed]}
        >
          <Text style={styles.secondaryLabel}>Tentar de novo</Text>
        </Pressable>
      </View>
    );
  } else if (id && !editing) {
    body = (
      <View style={styles.centered}>
        <Text accessibilityRole="alert" style={styles.body}>
          Esta conta não existe mais ou não está visível para você.
        </Text>
      </View>
    );
  } else {
    body = (
      <AccountForm
        key={editing?.id ?? 'new'}
        editing={editing}
        accounts={state.accounts}
        onDone={() => router.back()}
      />
    );
  }

  return (
    <View style={styles.container}>
      <View style={styles.header}>
        <Pressable
          testID="account-form-back"
          accessibilityRole="button"
          accessibilityLabel="Voltar para Contas"
          onPress={() => router.back()}
          style={styles.back}
        >
          <Icon name="back" color={theme.colors.ink} />
        </Pressable>
        <Text accessibilityRole="header" style={styles.title}>
          {title}
        </Text>
      </View>
      {body}
    </View>
  );
}

function AccountForm({
  editing,
  accounts,
  onDone,
}: {
  readonly editing: Account | null;
  readonly accounts: readonly Account[];
  readonly onDone: () => void;
}) {
  const { theme } = useUnistyles();
  const { accounts: service } = useDependencies();
  const [form, setForm] = useState<AccountFormInput>(() =>
    editing ? accountFormOf(editing) : emptyAccountForm(),
  );
  const [errors, setErrors] = useState<AccountFormErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);

  const isCard = isCardType(form.type);
  const noun = isCard ? 'cartão' : 'conta';
  const canChangeVisibility = editing === null || editing.ownedByMe;
  const payers = paymentAccountOptions(
    accounts.filter((a) => a.id !== editing?.id),
    form.visibility,
  );
  const paymentAccountId = payers.some((a) => a.id === form.paymentAccountId)
    ? form.paymentAccountId
    : null;

  const update = (patch: Partial<AccountFormInput>, field?: keyof AccountFormErrors) => {
    setForm((current) => ({ ...current, ...patch }));
    setError(null);
    if (field) setErrors((current) => ({ ...current, [field]: undefined }));
  };

  const save = async () => {
    if (busy) return;
    setBusy(true);
    setError(null);
    const result = await service.save({ ...form, paymentAccountId }, editing?.id);
    setBusy(false);
    if (result.ok) {
      onDone();
      return;
    }
    if (result.error.code === 'account.invalid-form' && 'fields' in result.error) {
      setErrors(result.error.fields);
    } else {
      setErrors({});
    }
    setError(result.error.message);
  };

  const remove = async () => {
    if (!editing || busy) return;
    setBusy(true);
    setError(null);
    const result = await service.remove(editing.id);
    setBusy(false);
    if (result.ok) {
      onDone();
      return;
    }
    setConfirmingDelete(false);
    setError(result.error.message);
  };

  return (
    <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
      <View style={styles.field} accessibilityRole="radiogroup" accessibilityLabel="Tipo">
        <Text style={styles.label}>Tipo</Text>
        <View style={styles.grid}>
          {ACCOUNT_TYPES.map((type) => {
            const selected = form.type === type;
            // Editando, conta não vira cartão e cartão não vira conta (regra da API).
            const disabled = editing !== null && isCardType(type) !== isCardType(editing.type);
            return (
              <Choice
                key={type}
                testID={`account-type-${type}`}
                label={ACCOUNT_TYPE_LABELS[type]}
                selected={selected}
                disabled={disabled}
                onPress={() => update({ type })}
              />
            );
          })}
        </View>
      </View>

      <Field label="Nome" error={errors.name}>
        <Input
          testID="account-name"
          accessibilityLabel="Nome"
          value={form.name}
          maxLength={ACCOUNT_NAME_MAX_LENGTH}
          placeholder={isCard ? 'Ex.: Cartão da casa' : 'Ex.: Conta do banco'}
          onChangeText={(name) => update({ name }, 'name')}
          invalid={errors.name !== undefined}
        />
      </Field>

      {isCard ? (
        <>
          <Field label="Limite" error={errors.creditLimit}>
            <Input
              testID="account-credit-limit"
              accessibilityLabel="Limite"
              value={form.creditLimit}
              keyboardType="decimal-pad"
              placeholder="R$ 0,00"
              onChangeText={(creditLimit) => update({ creditLimit }, 'creditLimit')}
              invalid={errors.creditLimit !== undefined}
              numeric
            />
          </Field>
          <View style={styles.row}>
            <View style={styles.flex}>
              <Field label="Fecha no dia" error={errors.closingDay}>
                <Input
                  testID="account-closing-day"
                  accessibilityLabel="Fecha no dia"
                  value={form.closingDay}
                  keyboardType="number-pad"
                  maxLength={2}
                  onChangeText={(closingDay) => update({ closingDay }, 'closingDay')}
                  invalid={errors.closingDay !== undefined}
                  numeric
                />
              </Field>
            </View>
            <View style={styles.flex}>
              <Field label="Vence no dia" error={errors.dueDay}>
                <Input
                  testID="account-due-day"
                  accessibilityLabel="Vence no dia"
                  value={form.dueDay}
                  keyboardType="number-pad"
                  maxLength={2}
                  onChangeText={(dueDay) => update({ dueDay }, 'dueDay')}
                  invalid={errors.dueDay !== undefined}
                  numeric
                />
              </Field>
            </View>
          </View>
          <View
            style={styles.field}
            accessibilityRole="radiogroup"
            accessibilityLabel="Fatura paga pela conta"
          >
            <Text style={styles.label}>Fatura paga pela conta</Text>
            {payers.length === 0 ? (
              <Text style={styles.hint}>
                {form.visibility === 'SHARED'
                  ? 'Cadastre antes uma conta compartilhada (corrente, poupança ou dinheiro) para pagar a fatura.'
                  : 'Cadastre antes uma conta corrente, poupança ou dinheiro para pagar a fatura.'}
              </Text>
            ) : (
              <View style={styles.options}>
                {payers.map((payer) => (
                  <Choice
                    key={payer.id}
                    testID={`account-payer-${payer.id}`}
                    label={payer.name}
                    detail={ACCOUNT_TYPE_LABELS[payer.type]}
                    selected={payer.id === paymentAccountId}
                    onPress={() => update({ paymentAccountId: payer.id }, 'paymentAccountId')}
                    radio
                  />
                ))}
              </View>
            )}
            {errors.paymentAccountId ? (
              <Text style={styles.fieldError}>{errors.paymentAccountId}</Text>
            ) : null}
          </View>
        </>
      ) : (
        <Field
          label="Saldo atual"
          error={errors.balance}
          hint="A partir daqui, entradas e saídas ajustam o saldo."
        >
          <Input
            testID="account-balance"
            accessibilityLabel="Saldo atual"
            value={form.balance}
            keyboardType="numbers-and-punctuation"
            placeholder="R$ 0,00"
            onChangeText={(balance) => update({ balance }, 'balance')}
            invalid={errors.balance !== undefined}
            numeric
          />
        </Field>
      )}

      <View style={styles.field} accessibilityRole="radiogroup" accessibilityLabel="Visibilidade">
        <Text style={styles.label}>Visibilidade</Text>
        <View style={styles.grid}>
          {(['SHARED', 'PRIVATE'] as const).map((visibility) => (
            <Choice
              key={visibility}
              testID={`account-visibility-${visibility}`}
              label={VISIBILITY_LABELS[visibility]}
              selected={form.visibility === visibility}
              disabled={!canChangeVisibility}
              onPress={() => update({ visibility })}
            />
          ))}
        </View>
        <Text style={styles.hint}>
          {canChangeVisibility
            ? VISIBILITY_HINTS[form.visibility]
            : 'Só quem criou pode mudar a visibilidade.'}
        </Text>
      </View>

      <View style={styles.switchRow}>
        <Text nativeID="account-include-label" style={styles.body}>
          Somar no saldo da tela Início
        </Text>
        <Switch
          testID="account-include-in-total"
          accessibilityLabel="Somar no saldo da tela Início"
          value={form.includeInTotal}
          onValueChange={(includeInTotal) => update({ includeInTotal })}
          trackColor={{ true: theme.colors.brand600, false: theme.colors.border }}
          thumbColor={theme.colors.surface000}
        />
      </View>

      {error ? (
        <Text accessibilityRole="alert" accessibilityLiveRegion="polite" style={styles.error}>
          {error}
        </Text>
      ) : null}

      {confirmingDelete && editing ? (
        <View style={styles.confirm} accessibilityRole="alert">
          <Text style={styles.confirmTitle}>Excluir {editing.name}?</Text>
          <Text style={styles.hint}>Isso não pode ser desfeito.</Text>
          <View style={styles.row}>
            <Pressable
              testID="account-delete-cancel"
              accessibilityRole="button"
              onPress={() => setConfirmingDelete(false)}
              style={({ pressed }) => [
                styles.secondaryButton,
                styles.flex,
                pressed && styles.dimmed,
              ]}
            >
              <Text style={styles.secondaryLabel}>Cancelar</Text>
            </Pressable>
            <Pressable
              testID="account-delete-confirm"
              accessibilityRole="button"
              accessibilityLabel={`Excluir ${noun}`}
              accessibilityState={{ disabled: busy, busy }}
              disabled={busy}
              onPress={() => void remove()}
              style={({ pressed }) => [
                styles.dangerButton,
                styles.flex,
                (pressed || busy) && styles.dimmed,
              ]}
            >
              <Text style={styles.dangerLabel}>Excluir</Text>
            </Pressable>
          </View>
        </View>
      ) : (
        <>
          <Pressable
            testID="account-save"
            accessibilityRole="button"
            accessibilityLabel={editing ? 'Salvar alterações' : `Adicionar ${noun}`}
            accessibilityState={{ disabled: busy, busy }}
            disabled={busy}
            onPress={() => void save()}
            style={({ pressed }) => [styles.primaryButton, (pressed || busy) && styles.dimmed]}
          >
            {busy ? (
              <ActivityIndicator color={theme.colors.onBrand} />
            ) : (
              <Text style={styles.primaryLabel}>
                {editing ? 'Salvar alterações' : `Adicionar ${noun}`}
              </Text>
            )}
          </Pressable>
          {editing ? (
            <Pressable
              testID="account-delete"
              accessibilityRole="button"
              onPress={() => setConfirmingDelete(true)}
              style={({ pressed }) => [styles.textButton, pressed && styles.dimmed]}
            >
              <Text style={styles.dangerText}>Excluir {noun}</Text>
            </Pressable>
          ) : null}
        </>
      )}
    </ScrollView>
  );
}

function Field({
  label,
  error,
  hint,
  children,
}: {
  readonly label: string;
  readonly error?: string | undefined;
  readonly hint?: string;
  readonly children: ReactNode;
}) {
  return (
    <View style={styles.field}>
      <Text style={styles.label}>{label}</Text>
      {children}
      {error ? (
        <Text style={styles.fieldError}>{error}</Text>
      ) : hint ? (
        <Text style={styles.hint}>{hint}</Text>
      ) : null}
    </View>
  );
}

function Input({
  invalid,
  numeric,
  ...props
}: TextInputProps & { readonly invalid: boolean; readonly numeric?: boolean }) {
  const { theme } = useUnistyles();
  return (
    <TextInput
      {...props}
      placeholderTextColor={theme.colors.inkMuted}
      style={[styles.input, numeric && styles.numeric, invalid && styles.inputInvalid]}
    />
  );
}

function Choice({
  testID,
  label,
  detail,
  selected,
  disabled = false,
  radio = false,
  onPress,
}: {
  readonly testID: string;
  readonly label: string;
  readonly detail?: string;
  readonly selected: boolean;
  readonly disabled?: boolean;
  readonly radio?: boolean;
  readonly onPress: () => void;
}) {
  return (
    <Pressable
      testID={testID}
      accessibilityRole="radio"
      accessibilityLabel={detail ? `${label}, ${detail}` : label}
      accessibilityState={{ selected, checked: selected, disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        radio ? styles.option : styles.choice,
        selected && styles.choiceSelected,
        disabled && styles.disabled,
        pressed && styles.dimmed,
      ]}
    >
      <Text style={[styles.choiceLabel, selected && styles.choiceLabelSelected]} numberOfLines={1}>
        {label}
      </Text>
      {detail ? (
        <Text style={[styles.hint, selected && styles.choiceLabelSelected]}>{detail}</Text>
      ) : null}
    </Pressable>
  );
}

const styles = StyleSheet.create((theme, rt) => ({
  container: {
    flex: 1,
    backgroundColor: theme.colors.surface100,
    paddingTop: rt.insets.top,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: theme.spacing[2],
    paddingTop: theme.spacing[4],
    paddingHorizontal: theme.spacing[4],
    paddingBottom: theme.spacing[2],
  },
  back: {
    width: 44,
    height: 44,
    borderRadius: theme.radius.md,
    alignItems: 'center',
    justifyContent: 'center',
  },
  title: {
    fontFamily: theme.font('display', 700),
    fontSize: 20,
    lineHeight: 28,
    color: theme.colors.ink,
  },
  centered: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    gap: theme.spacing[4],
    paddingHorizontal: theme.spacing[6],
  },
  content: {
    paddingHorizontal: theme.spacing[4],
    paddingTop: theme.spacing[2],
    paddingBottom: rt.insets.bottom + theme.spacing[6],
    gap: theme.spacing[4],
  },
  field: {
    gap: 6,
  },
  label: {
    fontFamily: theme.font('sans', 600),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
  },
  hint: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  fieldError: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.negative,
  },
  body: {
    flexShrink: 1,
    fontFamily: theme.font('sans', 400),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  grid: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: theme.spacing[2],
  },
  options: {
    gap: theme.spacing[2],
  },
  row: {
    flexDirection: 'row',
    gap: theme.spacing[2],
  },
  flex: {
    flex: 1,
  },
  choice: {
    flexGrow: 1,
    flexBasis: '45%',
    minHeight: 44,
    paddingHorizontal: theme.spacing[2],
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
    alignItems: 'center',
    justifyContent: 'center',
  },
  option: {
    minHeight: 48,
    paddingHorizontal: 12,
    paddingVertical: theme.spacing[1],
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
    justifyContent: 'center',
  },
  choiceSelected: {
    backgroundColor: theme.colors.brand600,
    borderColor: theme.colors.brand600,
  },
  choiceLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  choiceLabelSelected: {
    color: theme.colors.onBrand,
  },
  input: {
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
  numeric: {
    fontVariant: ['tabular-nums'],
  },
  inputInvalid: {
    borderColor: theme.colors.negative,
  },
  switchRow: {
    minHeight: 48,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 12,
  },
  error: {
    fontFamily: theme.font('sans', 500),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.negative,
  },
  confirm: {
    padding: 14,
    gap: 10,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.negative,
    backgroundColor: theme.colors.surface000,
  },
  confirmTitle: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  primaryButton: {
    minHeight: 52,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.brand600,
    alignItems: 'center',
    justifyContent: 'center',
  },
  primaryLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 16,
    lineHeight: 22,
    color: theme.colors.onBrand,
  },
  secondaryButton: {
    minHeight: 44,
    paddingHorizontal: theme.spacing[4],
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.inkMuted,
    alignItems: 'center',
    justifyContent: 'center',
  },
  secondaryLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  dangerButton: {
    minHeight: 44,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.negative,
    alignItems: 'center',
    justifyContent: 'center',
  },
  dangerLabel: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.surface000,
  },
  textButton: {
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  dangerText: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.negative,
  },
  disabled: {
    opacity: 0.45,
  },
  dimmed: {
    opacity: 0.7,
  },
}));
