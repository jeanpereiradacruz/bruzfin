import type { ReactNode } from 'react';
import {
  ActivityIndicator,
  Pressable,
  Text,
  TextInput,
  type TextInputProps,
  View,
} from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { useConnection } from '../hooks/useConnection';
import { Icon } from './icons';
import { OfflineBanner } from './OfflineBanner';

/** Peças dos formulários (contas, categorias, estabelecimentos), com toques ≥ 44px. */

export function FormHeader({
  title,
  backLabel,
  backTestID,
  onBack,
}: {
  readonly title: string;
  readonly backLabel: string;
  readonly backTestID: string;
  readonly onBack: () => void;
}) {
  const { theme } = useUnistyles();
  return (
    <>
      <View style={styles.header}>
        <Pressable
          testID={backTestID}
          accessibilityRole="button"
          accessibilityLabel={backLabel}
          onPress={onBack}
          style={styles.back}
        >
          <Icon name="back" color={theme.colors.ink} />
        </Pressable>
        <Text accessibilityRole="header" style={styles.title}>
          {title}
        </Text>
      </View>
      <OfflineBanner />
    </>
  );
}

export function Field({
  label,
  optional,
  error,
  hint,
  children,
}: {
  readonly label: string;
  readonly optional?: string;
  readonly error?: string | undefined;
  readonly hint?: string;
  readonly children: ReactNode;
}) {
  return (
    <View style={styles.field}>
      <Text style={styles.label}>
        {label}
        {optional ? <Text style={styles.optional}> {optional}</Text> : null}
      </Text>
      {children}
      {error ? (
        <Text style={styles.fieldError}>{error}</Text>
      ) : hint ? (
        <Text style={styles.hint}>{hint}</Text>
      ) : null}
    </View>
  );
}

export function Input({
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

export function Choice({
  testID,
  label,
  detail,
  selected,
  disabled = false,
  radio = false,
  segment = false,
  onPress,
}: {
  readonly testID: string;
  readonly label: string;
  readonly detail?: string;
  readonly selected: boolean;
  readonly disabled?: boolean;
  readonly radio?: boolean;
  /** Divide a linha por igual com as outras opções (ex.: Barras · Linha · Rosca). */
  readonly segment?: boolean;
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
        segment && styles.segment,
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

/**
 * Botão principal (salvar). Sem conexão com o servidor fica desabilitado com explicação: lançar e editar offline
 * ficam para depois. `requiresConnection={false}` para botões que só navegam.
 */
export function PrimaryButton({
  testID,
  label,
  busy = false,
  requiresConnection = true,
  onPress,
}: {
  readonly testID: string;
  readonly label: string;
  readonly busy?: boolean;
  readonly requiresConnection?: boolean;
  readonly onPress: () => void;
}) {
  const { theme } = useUnistyles();
  const connected = useConnection().online;
  const offline = requiresConnection && !connected;
  const disabled = busy || offline;
  return (
    <>
      {offline ? <OfflineNotice /> : null}
      <Pressable
        testID={testID}
        accessibilityRole="button"
        accessibilityLabel={label}
        accessibilityState={{ disabled, busy }}
        disabled={disabled}
        onPress={onPress}
        style={({ pressed }) => [styles.primaryButton, (pressed || disabled) && styles.dimmed]}
      >
        {busy ? (
          <ActivityIndicator color={theme.colors.onBrand} />
        ) : (
          <Text style={styles.primaryLabel}>{label}</Text>
        )}
      </Pressable>
    </>
  );
}

/** Explicação ao lado de um botão desabilitado por falta de conexão. */
export function OfflineNotice() {
  return (
    <Text testID="offline-notice" style={styles.hint}>
      Sem conexão com o servidor: dá para ver, mas salvar e excluir só quando ele voltar.
    </Text>
  );
}

export function SecondaryButton({
  testID,
  label,
  onPress,
  flex = false,
}: {
  readonly testID: string;
  readonly label: string;
  readonly onPress: () => void;
  readonly flex?: boolean;
}) {
  return (
    <Pressable
      testID={testID}
      accessibilityRole="button"
      onPress={onPress}
      style={({ pressed }) => [
        styles.secondaryButton,
        flex && styles.flex,
        pressed && styles.dimmed,
      ]}
    >
      <Text style={styles.secondaryLabel}>{label}</Text>
    </Pressable>
  );
}

export function DangerTextButton({
  testID,
  label,
  onPress,
}: {
  readonly testID: string;
  readonly label: string;
  readonly onPress: () => void;
}) {
  const offline = !useConnection().online;
  return (
    <Pressable
      testID={testID}
      accessibilityRole="button"
      accessibilityState={{ disabled: offline }}
      disabled={offline}
      onPress={onPress}
      style={({ pressed }) => [styles.textButton, (pressed || offline) && styles.dimmed]}
    >
      <Text style={styles.dangerText}>{label}</Text>
    </Pressable>
  );
}

/** Caixa de confirmação de exclusão, dentro do formulário (sem diálogo do sistema). */
export function DeleteConfirm({
  testIDPrefix,
  title,
  busy,
  confirmLabel,
  onCancel,
  onConfirm,
  children,
}: {
  readonly testIDPrefix: string;
  readonly title: string;
  readonly busy: boolean;
  readonly confirmLabel: string;
  readonly onCancel: () => void;
  readonly onConfirm: () => void;
  readonly children?: ReactNode;
}) {
  return (
    <View style={styles.confirm} accessibilityRole="alert">
      <Text style={styles.confirmTitle}>{title}</Text>
      {children ?? <Text style={styles.hint}>Isso não pode ser desfeito.</Text>}
      <View style={styles.row}>
        <SecondaryButton
          testID={`${testIDPrefix}-cancel`}
          label="Cancelar"
          onPress={onCancel}
          flex
        />
        <Pressable
          testID={`${testIDPrefix}-confirm`}
          accessibilityRole="button"
          accessibilityLabel={confirmLabel}
          accessibilityState={{ disabled: busy, busy }}
          disabled={busy}
          onPress={onConfirm}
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
  );
}

export function FormError({ message }: { readonly message: string | null }) {
  return message ? (
    <Text accessibilityRole="alert" accessibilityLiveRegion="polite" style={styles.error}>
      {message}
    </Text>
  ) : null;
}

export const formStyles = StyleSheet.create((theme, rt) => ({
  container: {
    flex: 1,
    backgroundColor: theme.colors.surface100,
    paddingTop: rt.insets.top,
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
}));

const styles = StyleSheet.create((theme) => ({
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
  field: {
    gap: 6,
  },
  label: {
    fontFamily: theme.font('sans', 600),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.ink,
  },
  optional: {
    fontFamily: theme.font('sans', 400),
    color: theme.colors.inkMuted,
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
  error: {
    fontFamily: theme.font('sans', 500),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.negative,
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
  segment: {
    flexBasis: 0,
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
