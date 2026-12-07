import {
  CATEGORY_ICON_LABELS,
  CATEGORY_ICONS,
  CATEGORY_KIND_LABELS,
  CATEGORY_KINDS,
  CATEGORY_NAME_MAX_LENGTH,
  type Category,
  type CategoryFormErrors,
  type CategoryFormInput,
  type CategoryKind,
  categoryFormOf,
  emptyCategoryForm,
  merchantCountLabel,
  replacementOptions,
} from '@bruzfin/core';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { type ReactNode, useState } from 'react';
import { ActivityIndicator, Pressable, ScrollView, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useDependencies } from '../../composition/AppProviders';
import { CategoryGlyph } from '../components/CategoryGlyph';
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
import { useCatalog } from '../hooks/useCatalog';

const KIND_HINTS: Record<CategoryKind, string> = {
  EXPENSE: 'Gastos: entram nas saídas, nos gráficos e no limite do mês.',
  INCOME: 'Dinheiro que entra: salário, reembolsos, rendimentos.',
  TRANSFER:
    'Transferência entre contas e pagamento de fatura: muda o saldo, mas não conta como gasto nem entrada.',
};

/** Nova categoria (`/categoria`) ou edição (`/categoria?id=...`), seguindo App-Categoria. */
export function CategoryFormScreen() {
  const router = useRouter();
  const { theme } = useUnistyles();
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { state, reload } = useCatalog();

  const editing =
    state.status === 'ready' && id ? (state.categories.find((c) => c.id === id) ?? null) : null;

  let body: ReactNode = null;
  if (state.status === 'loading') {
    body = (
      <View style={formStyles.centered}>
        <ActivityIndicator color={theme.colors.brand600} accessibilityLabel="Carregando" />
      </View>
    );
  } else if (state.status === 'error') {
    body = (
      <View style={formStyles.centered}>
        <Text accessibilityRole="alert" style={formStyles.body}>
          {state.error.message}
        </Text>
        <SecondaryButton
          testID="category-form-retry"
          label="Tentar de novo"
          onPress={() => void reload()}
        />
      </View>
    );
  } else if (id && !editing) {
    body = (
      <View style={formStyles.centered}>
        <Text accessibilityRole="alert" style={formStyles.body}>
          Esta categoria não existe mais. Outro membro do lar pode ter excluído.
        </Text>
      </View>
    );
  } else {
    body = (
      <CategoryForm
        key={editing?.id ?? 'new'}
        editing={editing}
        categories={state.categories}
        onDone={() => router.back()}
      />
    );
  }

  return (
    <View style={formStyles.container}>
      <FormHeader
        title={id ? 'Editar categoria' : 'Nova categoria'}
        backLabel="Voltar para Cadastros"
        backTestID="category-form-back"
        onBack={() => router.back()}
      />
      {body}
    </View>
  );
}

function CategoryForm({
  editing,
  categories,
  onDone,
}: {
  readonly editing: Category | null;
  readonly categories: readonly Category[];
  readonly onDone: () => void;
}) {
  const { theme } = useUnistyles();
  const { catalog } = useDependencies();
  const [form, setForm] = useState<CategoryFormInput>(() =>
    editing ? categoryFormOf(editing) : emptyCategoryForm(),
  );
  const [errors, setErrors] = useState<CategoryFormErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const replacements = editing ? replacementOptions(categories, editing) : [];
  const [moveTo, setMoveTo] = useState<string | null>(null);

  const update = (patch: Partial<CategoryFormInput>, field?: keyof CategoryFormErrors) => {
    setForm((current) => ({ ...current, ...patch }));
    setError(null);
    if (field) setErrors((current) => ({ ...current, [field]: undefined }));
  };

  const save = async () => {
    if (busy) return;
    setBusy(true);
    setError(null);
    const result = await catalog.saveCategory(form, editing?.id);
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
    if (!moveTo) {
      setError('Escolha para qual categoria vão os estabelecimentos e lançamentos.');
      return;
    }
    setBusy(true);
    setError(null);
    const result = await catalog.removeCategory(editing.id, moveTo);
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
      <Field label="Nome" error={errors.name}>
        <Input
          testID="category-name"
          accessibilityLabel="Nome"
          value={form.name}
          maxLength={CATEGORY_NAME_MAX_LENGTH}
          placeholder="Ex.: Mercado"
          onChangeText={(name) => update({ name }, 'name')}
          invalid={errors.name !== undefined}
        />
      </Field>

      <View style={formStyles.field} accessibilityRole="radiogroup" accessibilityLabel="Usada em">
        <Text style={formStyles.label}>Usada em</Text>
        <View style={formStyles.options}>
          {CATEGORY_KINDS.map((kind) => (
            <Choice
              key={kind}
              testID={`category-kind-${kind}`}
              label={CATEGORY_KIND_LABELS[kind]}
              selected={form.kind === kind}
              onPress={() => update({ kind }, 'limit')}
              radio
            />
          ))}
        </View>
        <Text style={formStyles.hint}>{KIND_HINTS[form.kind]}</Text>
      </View>

      <View style={formStyles.field} accessibilityRole="radiogroup" accessibilityLabel="Ícone">
        <Text style={formStyles.label}>Ícone</Text>
        <View style={styles.icons}>
          {CATEGORY_ICONS.map((icon) => {
            const selected = form.icon === icon;
            return (
              <Pressable
                key={icon}
                testID={`category-icon-${icon}`}
                accessibilityRole="radio"
                accessibilityLabel={`Ícone ${CATEGORY_ICON_LABELS[icon]}`}
                accessibilityState={{ selected, checked: selected }}
                onPress={() => update({ icon })}
                style={[styles.icon, selected && styles.iconSelected]}
              >
                <CategoryGlyph
                  icon={icon}
                  color={selected ? theme.colors.brand600 : theme.colors.inkMuted}
                />
              </Pressable>
            );
          })}
        </View>
      </View>

      {form.kind === 'EXPENSE' ? (
        <Field
          label="Limite mensal"
          optional="(opcional)"
          error={errors.limit}
          hint="Avisamos dentro do app quando os gastos chegarem a 80% do limite."
        >
          <Input
            testID="category-limit"
            accessibilityLabel="Limite mensal"
            value={form.limit}
            keyboardType="decimal-pad"
            placeholder="R$ 0,00"
            onChangeText={(limit) => update({ limit }, 'limit')}
            invalid={errors.limit !== undefined}
            numeric
          />
        </Field>
      ) : null}

      {editing ? (
        <Text style={formStyles.hint}>{merchantCountLabel(editing.merchantCount)}</Text>
      ) : null}

      <FormError message={error} />

      {confirmingDelete && editing ? (
        <DeleteConfirm
          testIDPrefix="category-delete"
          title={`Excluir a categoria ${editing.name}?`}
          busy={busy}
          confirmLabel="Excluir categoria"
          onCancel={() => setConfirmingDelete(false)}
          onConfirm={() => void remove()}
        >
          <View
            style={formStyles.options}
            accessibilityRole="radiogroup"
            accessibilityLabel="Os estabelecimentos e lançamentos dela vão para"
          >
            <Text style={formStyles.hint}>Os estabelecimentos e lançamentos dela vão para:</Text>
            {replacements.map((category) => (
              <Choice
                key={category.id}
                testID={`category-move-to-${category.id}`}
                label={category.name}
                selected={moveTo === category.id}
                onPress={() => {
                  setMoveTo(category.id);
                  setError(null);
                }}
                radio
              />
            ))}
          </View>
        </DeleteConfirm>
      ) : (
        <>
          <PrimaryButton
            testID="category-save"
            label={editing ? 'Salvar alterações' : 'Criar categoria'}
            busy={busy}
            onPress={() => void save()}
          />
          {editing ? (
            replacements.length > 0 ? (
              <DangerTextButton
                testID="category-delete"
                label="Excluir categoria"
                onPress={() => {
                  setConfirmingDelete(true);
                  setError(null);
                }}
              />
            ) : (
              <Text style={[formStyles.hint, styles.center]}>
                É a única categoria deste tipo, então não pode ser excluída.
              </Text>
            )
          ) : null}
        </>
      )}
    </ScrollView>
  );
}

const styles = StyleSheet.create((theme) => ({
  icons: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: theme.spacing[2],
  },
  icon: {
    width: 48,
    height: 48,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
    alignItems: 'center',
    justifyContent: 'center',
  },
  iconSelected: {
    borderWidth: 2,
    borderColor: theme.colors.brand600,
    backgroundColor: theme.colors.brand100,
  },
  center: {
    textAlign: 'center',
  },
}));
