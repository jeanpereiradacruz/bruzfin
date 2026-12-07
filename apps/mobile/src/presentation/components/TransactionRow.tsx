import { type Category, signedAmount, type Transaction } from '@bruzfin/core';
import { Pressable, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { CategoryGlyph } from './CategoryGlyph';

/** Linha de lançamento: ícone da categoria, descrição, detalhe e valor com sinal (nunca só cor). */
export function TransactionRow({
  transaction,
  category,
  meta,
  last,
  onPress,
}: {
  readonly transaction: Transaction;
  readonly category: Category | undefined;
  readonly meta: string;
  readonly last: boolean;
  readonly onPress: () => void;
}) {
  const { theme } = useUnistyles();
  const income = transaction.direction === 'IN';
  const amount = signedAmount(transaction);
  return (
    <Pressable
      testID={`transaction-${transaction.id}`}
      accessibilityRole="button"
      accessibilityLabel={`${transaction.description}, ${income ? 'entrada' : 'saída'} ${amount}, ${meta}`}
      accessibilityHint="Toque para editar"
      onPress={onPress}
      style={({ pressed }) => [styles.row, !last && styles.rule, pressed && styles.dimmed]}
    >
      <View style={styles.iconBox}>
        <CategoryGlyph icon={category?.icon ?? 'OTHER'} color={theme.colors.brand600} size={20} />
      </View>
      <View style={styles.text}>
        <Text style={styles.title} numberOfLines={1}>
          {transaction.description}
        </Text>
        <Text style={styles.meta} numberOfLines={1}>
          {meta}
        </Text>
      </View>
      <Text style={[styles.amount, income ? styles.positive : styles.negative]}>
        {income ? '▲' : '▼'} {amount}
      </Text>
    </Pressable>
  );
}

const styles = StyleSheet.create((theme) => ({
  row: {
    minHeight: 60,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    paddingVertical: theme.spacing[2],
  },
  rule: {
    borderBottomWidth: 1,
    borderBottomColor: theme.colors.border,
  },
  iconBox: {
    width: 36,
    height: 36,
    borderRadius: theme.radius.md,
    backgroundColor: theme.colors.brand100,
    alignItems: 'center',
    justifyContent: 'center',
  },
  text: {
    flex: 1,
    gap: 2,
  },
  title: {
    fontFamily: theme.font('sans', 600),
    fontSize: 15,
    lineHeight: 22,
    color: theme.colors.ink,
  },
  meta: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
  amount: {
    fontFamily: theme.font('display', 700),
    fontSize: 15,
    lineHeight: 22,
    fontVariant: ['tabular-nums'],
  },
  positive: {
    color: theme.colors.positive,
  },
  negative: {
    color: theme.colors.negative,
  },
  dimmed: {
    opacity: 0.7,
  },
}));
