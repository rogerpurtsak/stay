import { View, Text } from 'react-native';
import { Stay } from '../stays/types';
import { priceSummary, isSandbox, SANDBOX_LABEL } from '../stays/format';

type Props = {
  stay: Stay;
  /** White text for use over photos. */
  light?: boolean;
  align?: 'left' | 'right';
  /** Compact: price line only. */
  compact?: boolean;
};

/** One place that renders a trip-scoped price truthfully: current, expired, unavailable or absent. */
export function StayPrice({ stay, light = false, align = 'left', compact = false }: Props) {
  const p = priceSummary(stay);
  const strong = light ? '#fff' : '#111827';
  const soft = light ? 'rgba(255,255,255,0.75)' : '#6B7280';
  const warn = light ? '#FDE68A' : '#B45309';
  const textAlign = align;
  const alignItems = align === 'right' ? 'flex-end' : 'flex-start';

  const primaryColor = p.hasPrice ? strong : warn;

  return (
    <View style={{ alignItems }}>
      <Text style={{ color: primaryColor, fontWeight: '700', fontSize: compact ? 14 : 17, textAlign }}>{p.primary}</Text>
      {!compact && p.secondary ? (
        <Text style={{ color: soft, fontSize: 12, textAlign }}>{p.secondary}</Text>
      ) : null}
      {!compact && p.note ? (
        <Text style={{ color: soft, fontSize: 11, textAlign }}>{p.note}</Text>
      ) : null}
      {isSandbox(stay) ? (
        <Text style={{ color: soft, fontSize: 11, marginTop: 2, textAlign }}>{SANDBOX_LABEL}</Text>
      ) : null}
    </View>
  );
}
