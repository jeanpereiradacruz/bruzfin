import {
  CATEGORY_KIND_LABELS,
  CATEGORY_KINDS,
  type Category,
  emptyMerchantForm,
  MERCHANT_MAX_TAGS,
  MERCHANT_NAME_MAX_LENGTH,
  type Merchant,
  type MerchantFormErrors,
  type MerchantFormInput,
  merchantFormOf,
  normalizeTagName,
  type Tag,
} from '@bruzfin/core';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { type ReactNode, useState } from 'react';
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
import { useCatalog } from '../hooks/useCatalog';

/** Quantas tags do lar aparecem como sugestão para tocar e adicionar. */
const SUGGESTIONS = 8;

/** Novo estabelecimento (`/estabelecimento`) ou edição (`/estabelecimento?id=...`), seguindo App-Estabelecimento. */
export function MerchantFormScreen() {
  const router = useRouter();
  const { theme } = useUnistyles();
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { state, reload } = useCatalog();

  const editing =
    state.status === 'ready' && id ? (state.merchants.find((m) => m.id === id) ?? null) : null;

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
          testID="merchant-form-retry"
          label="Tentar de novo"
          onPress={() => void reload()}
        />
      </View>
    );
  } else if (id && !editing) {
    body = (
      <View style={formStyles.centered}>
        <Text accessibilityRole="alert" style={formStyles.body}>
          Este estabelecimento não existe mais. Outro membro do lar pode ter excluído.
        </Text>
      </View>
    );
  } else {
    body = (
      <MerchantForm
        key={editing?.id ?? 'new'}
        editing={editing}
        categories={state.categories}
        tags={state.tags}
        onDone={() => router.back()}
      />
    );
  }

  return (
    <View style={formStyles.container}>
      <FormHeader
        title={id ? 'Editar estabelecimento' : 'Novo estabelecimento'}
        backLabel="Voltar para Cadastros"
        backTestID="merchant-form-back"
        onBack={() => router.back()}
      />
      {body}
    </View>
  );
}

function MerchantForm({
  editing,
  categories,
  tags,
  onDone,
}: {
  readonly editing: Merchant | null;
  readonly categories: readonly Category[];
  readonly tags: readonly Tag[];
  readonly onDone: () => void;
}) {
  const { theme } = useUnistyles();
  const { catalog } = useDependencies();
  const [form, setForm] = useState<MerchantFormInput>(() =>
    editing ? merchantFormOf(editing) : emptyMerchantForm(),
  );
  const [errors, setErrors] = useState<MerchantFormErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const [newTag, setNewTag] = useState('');
  const [tagError, setTagError] = useState<string | null>(null);

  const update = (patch: Partial<MerchantFormInput>, field?: keyof MerchantFormErrors) => {
    setForm((current) => ({ ...current, ...patch }));
    setError(null);
    if (field) setErrors((current) => ({ ...current, [field]: undefined }));
  };

  const addTag = (typed: string) => {
    const name = normalizeTagName(typed);
    if (name === null) {
      setTagError('Use até 30 letras sem acento, números e hífens.');
      return;
    }
    if (!form.tags.includes(name)) {
      if (form.tags.length >= MERCHANT_MAX_TAGS) {
        setTagError(`Use no máximo ${MERCHANT_MAX_TAGS} tags.`);
        return;
      }
      update({ tags: [...form.tags, name].sort() }, 'tags');
    }
    setNewTag('');
    setTagError(null);
  };

  const suggestions = tags.filter((t) => !form.tags.includes(t.name)).slice(0, SUGGESTIONS);

  const save = async () => {
    if (busy) return;
    setBusy(true);
    setError(null);
    const result = await catalog.saveMerchant(form, editing?.id);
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
    const result = await catalog.removeMerchant(editing.id);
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
          testID="merchant-name"
          accessibilityLabel="Nome"
          value={form.name}
          maxLength={MERCHANT_NAME_MAX_LENGTH}
          placeholder="Ex.: Padaria Bom Grão"
          onChangeText={(name) => update({ name }, 'name')}
          invalid={errors.name !== undefined}
        />
      </Field>

      <Field
        label="Nome no extrato"
        optional="(para reconhecer na importação)"
        error={errors.statementName}
        hint="Como aparece no extrato ou na fatura do banco."
      >
        <Input
          testID="merchant-statement-name"
          accessibilityLabel="Nome no extrato"
          value={form.statementName}
          maxLength={MERCHANT_NAME_MAX_LENGTH}
          autoCapitalize="characters"
          placeholder="Ex.: PADARIA BOM GRAO"
          onChangeText={(statementName) => update({ statementName }, 'statementName')}
          invalid={errors.statementName !== undefined}
        />
      </Field>

      <View style={formStyles.field} accessibilityRole="radiogroup" accessibilityLabel="Categoria">
        <Text style={formStyles.label}>Categoria</Text>
        {CATEGORY_KINDS.map((kind) => {
          const items = categories.filter((c) => c.kind === kind);
          if (items.length === 0) return null;
          return (
            <View key={kind} style={styles.kindGroup}>
              <Text style={formStyles.hint}>{CATEGORY_KIND_LABELS[kind]}</Text>
              <View style={formStyles.grid}>
                {items.map((category) => (
                  <Choice
                    key={category.id}
                    testID={`merchant-category-${category.id}`}
                    label={category.name}
                    selected={form.categoryId === category.id}
                    onPress={() => update({ categoryId: category.id }, 'categoryId')}
                  />
                ))}
              </View>
            </View>
          );
        })}
        {errors.categoryId ? <Text style={styles.fieldError}>{errors.categoryId}</Text> : null}
      </View>

      <View style={formStyles.field}>
        <Text style={formStyles.label}>Tags padrão</Text>
        <Text style={formStyles.hint}>Entram automaticamente em toda compra feita aqui.</Text>
        {form.tags.length > 0 ? (
          <View style={styles.chips}>
            {form.tags.map((tag) => (
              <Pressable
                key={tag}
                testID={`merchant-tag-${tag}`}
                accessibilityRole="button"
                accessibilityLabel={`Remover #${tag}`}
                onPress={() => update({ tags: form.tags.filter((t) => t !== tag) }, 'tags')}
                style={({ pressed }) => [
                  styles.chip,
                  styles.chipSelected,
                  pressed && styles.dimmed,
                ]}
              >
                <Text style={styles.chipLabelSelected}>#{tag}</Text>
                <Icon name="close" color={theme.colors.onBrand} size={14} strokeWidth={2} />
              </Pressable>
            ))}
          </View>
        ) : null}
        <View style={styles.addTagRow}>
          <TextInput
            testID="merchant-new-tag"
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
            onSubmitEditing={() => addTag(newTag)}
            style={[styles.tagInput, tagError !== null && styles.inputInvalid]}
          />
          <Pressable
            testID="merchant-add-tag"
            accessibilityRole="button"
            accessibilityLabel="Adicionar tag"
            onPress={() => addTag(newTag)}
            style={({ pressed }) => [styles.addTag, pressed && styles.dimmed]}
          >
            <Icon name="plus" color={theme.colors.brand600} size={18} strokeWidth={2} />
            <Text style={styles.addTagLabel}>Adicionar</Text>
          </Pressable>
        </View>
        {tagError || errors.tags ? (
          <Text style={styles.fieldError}>{tagError ?? errors.tags}</Text>
        ) : null}
        {suggestions.length > 0 ? (
          <View style={styles.chips}>
            {suggestions.map((tag) => (
              <Pressable
                key={tag.id}
                testID={`merchant-suggested-tag-${tag.name}`}
                accessibilityRole="button"
                accessibilityLabel={`Adicionar #${tag.name}`}
                onPress={() => addTag(tag.name)}
                style={({ pressed }) => [styles.chip, pressed && styles.dimmed]}
              >
                <Text style={styles.chipLabel}>#{tag.name}</Text>
              </Pressable>
            ))}
          </View>
        ) : null}
      </View>

      <FormError message={error} />

      {confirmingDelete && editing ? (
        <DeleteConfirm
          testIDPrefix="merchant-delete"
          title={`Excluir ${editing.name}?`}
          busy={busy}
          confirmLabel="Excluir estabelecimento"
          onCancel={() => setConfirmingDelete(false)}
          onConfirm={() => void remove()}
        />
      ) : (
        <>
          <PrimaryButton
            testID="merchant-save"
            label={editing ? 'Salvar alterações' : 'Adicionar estabelecimento'}
            busy={busy}
            onPress={() => void save()}
          />
          {editing ? (
            <DangerTextButton
              testID="merchant-delete"
              label="Excluir estabelecimento"
              onPress={() => setConfirmingDelete(true)}
            />
          ) : null}
        </>
      )}
    </ScrollView>
  );
}

const styles = StyleSheet.create((theme) => ({
  kindGroup: {
    gap: 6,
  },
  fieldError: {
    fontFamily: theme.font('sans', 500),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.negative,
  },
  chips: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: theme.spacing[2],
  },
  chip: {
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    paddingHorizontal: 12,
    borderRadius: 999,
    borderWidth: 1,
    borderColor: theme.colors.border,
    backgroundColor: theme.colors.surface000,
  },
  chipSelected: {
    borderColor: theme.colors.brand600,
    backgroundColor: theme.colors.brand600,
  },
  chipLabel: {
    fontFamily: theme.font('sans', 500),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
  },
  chipLabelSelected: {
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
  inputInvalid: {
    borderColor: theme.colors.negative,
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
