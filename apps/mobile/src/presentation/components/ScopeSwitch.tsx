import { SUMMARY_SCOPE_LABELS, type SummaryScope } from '@bruzfin/core';
import { Pressable, Text, View } from 'react-native';
import { StyleSheet } from 'react-native-unistyles';

const SCOPES: readonly SummaryScope[] = ['HOUSEHOLD', 'MINE'];

type ScopeSwitchProps = {
  readonly scope: SummaryScope;
  readonly onChange: (scope: SummaryScope) => void;
  /** Prefixo dos testIDs: `<prefixo>-HOUSEHOLD` e `<prefixo>-MINE`. */
  readonly testIDPrefix: string;
};

/** Filtro "Lar · Só eu" das telas Início e Gráficos. */
export function ScopeSwitch({ scope, onChange, testIDPrefix }: ScopeSwitchProps) {
  return (
    <View style={styles.segments} accessibilityRole="radiogroup" accessibilityLabel="Mostrar">
      {SCOPES.map((option) => {
        const selected = scope === option;
        return (
          <Pressable
            key={option}
            testID={`${testIDPrefix}-${option}`}
            accessibilityRole="radio"
            accessibilityState={{ selected, checked: selected }}
            onPress={() => onChange(option)}
            style={[styles.segment, selected && styles.segmentSelected]}
          >
            <Text style={[styles.segmentLabel, selected && styles.segmentLabelSelected]}>
              {SUMMARY_SCOPE_LABELS[option]}
            </Text>
          </Pressable>
        );
      })}
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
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
}));
