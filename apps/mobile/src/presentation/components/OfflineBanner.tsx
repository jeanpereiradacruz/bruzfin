import { offlineLabel } from '@bruzfin/core';
import { Text, View } from 'react-native';
import { StyleSheet } from 'react-native-unistyles';
import { useConnection } from '../hooks/useConnection';

/** "Sem conexão · atualizado em…": os dados vêm do cache do aparelho e podem estar desatualizados. */
export function OfflineBanner() {
  const state = useConnection();
  const label = offlineLabel(state, Date.now());
  if (label === null) return null;
  return (
    <View testID="offline-banner" style={styles.banner} accessibilityLiveRegion="polite">
      <Text style={styles.title}>{label}</Text>
      <Text style={styles.body}>
        Mostrando o que foi carregado antes. Lançar e editar voltam quando o servidor responder.
      </Text>
    </View>
  );
}

const styles = StyleSheet.create((theme) => ({
  banner: {
    marginHorizontal: theme.spacing[4],
    marginBottom: theme.spacing[2],
    padding: 12,
    gap: 2,
    borderRadius: theme.radius.md,
    borderWidth: 1,
    borderColor: theme.colors.gold500,
    backgroundColor: theme.colors.surface000,
  },
  title: {
    fontFamily: theme.font('sans', 600),
    fontSize: 14,
    lineHeight: 20,
    color: theme.colors.ink,
    fontVariant: ['tabular-nums'],
  },
  body: {
    fontFamily: theme.font('sans', 400),
    fontSize: 13,
    lineHeight: 18,
    color: theme.colors.inkMuted,
  },
}));
