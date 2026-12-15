import { ComingSoonCard } from '../presentation/components/ComingSoonCard';
import { Screen } from '../presentation/components/Screen';

/** Formulário de gráfico: chega na KAN-51. */
export default function ChartFormRoute() {
  return (
    <Screen title="Gráfico">
      <ComingSoonCard description="Criar e editar gráficos com prévia." />
    </Screen>
  );
}
