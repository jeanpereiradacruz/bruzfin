import type { CategoryIcon } from '@bruzfin/core';
import Svg, { Path } from 'react-native-svg';

/** Traços dos ícones de categoria do design (viewBox 24×24). */
const PATHS: Readonly<Record<CategoryIcon | 'STORE', string>> = {
  HOME: 'M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z',
  FOOD: 'M7 3v8M5 3v5a2 2 0 0 0 4 0V3M7 11v10M17 3c-2 2-2 6 0 8v10',
  CAR: 'M5 16v-5l2-5h10l2 5v5H5zM7 16v3M17 16v3',
  HEALTH: 'M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.5-7 10-7 10z',
  FUN: 'm12 4 2.4 5 5.6.8-4 3.9.9 5.5L12 16.6 7.1 19.2 8 13.7 4 9.8 9.6 9z',
  SHIRT: 'M8 4 3 7l2 4 2-1v10h10V10l2 1 2-4-5-3c0 2-1.5 3-4 3S8 6 8 4z',
  BOOK: 'M4 5a2 2 0 0 1 2-2h13v16H6a2 2 0 0 0-2 2zM4 21V5',
  GRAD: 'M2 9l10-5 10 5-10 5zM6 11v5c3 2 9 2 12 0v-5M22 9v6',
  GIFT: 'M4 10h16v10H4zM3 7h18v3H3zM12 7v13M12 7S10 3 8 4s0 3 4 3 6-2 4-3-4 3-4 3',
  PLANE: 'M3 13l18-8-6 16-3-7z',
  WALLET: 'M3 7h18v13H3zM3 7l3-4h12l3 4M16 14h2',
  BOLT: 'M13 3 5 14h6l-1 7 8-11h-6z',
  SWAP: 'M4 8h15l-4-4M20 16H5l4 4',
  OTHER: 'M5 12h.01M12 12h.01M19 12h.01',
  STORE: 'M4 9l1.5-5h13L20 9M4 9v11h16V9M4 9h16M10 20v-6h4v6',
};

/** Ícone decorativo de categoria (ou loja, para estabelecimentos); o rótulo acessível fica no botão. */
export function CategoryGlyph({
  icon,
  color,
  size = 22,
}: {
  readonly icon: CategoryIcon | 'STORE';
  readonly color: string;
  readonly size?: number;
}) {
  return (
    <Svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      accessibilityElementsHidden
      importantForAccessibility="no-hide-descendants"
      testID={`glyph-${icon}`}
    >
      <Path
        d={PATHS[icon]}
        stroke={color}
        strokeWidth={icon === 'OTHER' ? 3 : 1.5}
        strokeLinecap="round"
        strokeLinejoin="round"
        fill="none"
      />
    </Svg>
  );
}
