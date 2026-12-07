import { addMonths, monthLabel, type YearMonth } from '@bruzfin/core';
import { Pressable, Text, View } from 'react-native';
import { StyleSheet, useUnistyles } from 'react-native-unistyles';
import { Icon } from './icons';

/** "‹ Novembro 2026 ›": navega entre meses; não passa do mês atual. */
export function MonthSwitcher({
  month,
  current,
  onChange,
  testIDPrefix,
}: {
  readonly month: YearMonth;
  /** Mês de hoje: o limite para avançar. */
  readonly current: YearMonth;
  readonly onChange: (month: YearMonth) => void;
  readonly testIDPrefix: string;
}) {
  const { theme } = useUnistyles();
  const canAdvance = month < current;
  return (
    <View style={styles.row}>
      <Pressable
        testID={`${testIDPrefix}-previous`}
        accessibilityRole="button"
        accessibilityLabel={`Mês anterior, ${monthLabel(addMonths(month, -1))}`}
        onPress={() => onChange(addMonths(month, -1))}
        style={({ pressed }) => [styles.arrow, pressed && styles.dimmed]}
      >
        <Icon name="back" color={theme.colors.ink} />
      </Pressable>
      <Text accessibilityRole="header" style={styles.label}>
        {monthLabel(month)}
      </Text>
      <Pressable
        testID={`${testIDPrefix}-next`}
        accessibilityRole="button"
        accessibilityLabel={`Próximo mês, ${monthLabel(addMonths(month, 1))}`}
        accessibilityState={{ disabled: !canAdvance }}
        disabled={!canAdvance}
        onPress={() => onChange(addMonths(month, 1))}
        style={({ pressed }) => [styles.arrow, (!canAdvance || pressed) && styles.dimmed]}
      >
        <Icon name="forward" color={canAdvance ? theme.colors.ink : theme.colors.inkMuted} />
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  arrow: {
    width: theme.minTouchTarget,
    height: theme.minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: theme.radius.md,
  },
  label: {
    fontFamily: theme.font('display', 700),
    fontSize: 16,
    lineHeight: 24,
    color: theme.colors.ink,
  },
  dimmed: {
    opacity: 0.5,
  },
}));
