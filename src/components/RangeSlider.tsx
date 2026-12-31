import { useRef, useState } from 'react';
import { View, PanResponder, LayoutChangeEvent } from 'react-native';
import { SliderScale, binStart, positionOf, valueAt } from '../trips/priceRange';

const THUMB = 28;
const BAR_AREA = 56;

type Props = {
  scale: SliderScale;
  low: number;
  high: number;
  /** Stays per histogram bin, drawn above the track. */
  bars: number[];
  onChange: (low: number, high: number) => void;
};

/** Two-handle price slider with a histogram, like the price filter on booking sites. */
export function RangeSlider({ scale, low, high, bars, onChange }: Props) {
  const [width, setWidth] = useState(0);
  const track = Math.max(1, width - THUMB);

  // the responders are created once; they read the latest props through this ref
  const latest = useRef({ scale, low, high, track, onChange });
  latest.current = { scale, low, high, track, onChange };
  const startX = useRef(0);

  const responder = (which: 'low' | 'high') =>
    PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: () => {
        const c = latest.current;
        startX.current = positionOf(which === 'low' ? c.low : c.high, c.track, c.scale);
      },
      onPanResponderMove: (_, g) => {
        const c = latest.current;
        const v = valueAt(startX.current + g.dx, c.track, c.scale);
        if (which === 'low') {
          const next = Math.min(v, c.high - c.scale.step);
          if (next !== c.low) c.onChange(Math.max(c.scale.min, next), c.high);
        } else {
          const next = Math.max(v, c.low + c.scale.step);
          if (next !== c.high) c.onChange(c.low, Math.min(c.scale.max, next));
        }
      },
    });
  const lowPan = useRef(responder('low')).current;
  const highPan = useRef(responder('high')).current;

  const xLow = positionOf(low, track, scale);
  const xHigh = positionOf(high, track, scale);
  const tallest = Math.max(1, ...bars);
  const binWidth = (scale.max - scale.min) / Math.max(1, bars.length);

  return (
    <View onLayout={(e: LayoutChangeEvent) => setWidth(e.nativeEvent.layout.width)}>
      <View style={{ height: BAR_AREA, flexDirection: 'row', alignItems: 'flex-end', marginHorizontal: THUMB / 2 }}>
        {bars.map((count, i) => {
          const start = binStart(i, scale, bars.length);
          const inside = start + binWidth > low && start < high;
          return (
            <View
              key={i}
              style={{
                flex: 1,
                marginHorizontal: 1,
                height: count === 0 ? 2 : Math.max(4, (count / tallest) * BAR_AREA),
                borderTopLeftRadius: 2,
                borderTopRightRadius: 2,
                backgroundColor: inside ? '#111827' : '#E5E7EB',
              }}
            />
          );
        })}
      </View>

      <View style={{ height: THUMB, justifyContent: 'center' }}>
        <View style={{ position: 'absolute', left: THUMB / 2, right: THUMB / 2, height: 3, borderRadius: 2, backgroundColor: '#E5E7EB' }} />
        <View style={{ position: 'absolute', left: THUMB / 2 + xLow, width: Math.max(0, xHigh - xLow), height: 3, backgroundColor: '#111827' }} />
        {[{ x: xLow, pan: lowPan, key: 'low' }, { x: xHigh, pan: highPan, key: 'high' }].map(t => (
          <View
            key={t.key}
            {...t.pan.panHandlers}
            hitSlop={{ top: 14, bottom: 14, left: 10, right: 10 }}
            style={{
              position: 'absolute',
              left: t.x,
              width: THUMB,
              height: THUMB,
              borderRadius: THUMB / 2,
              backgroundColor: 'white',
              borderWidth: 1,
              borderColor: '#D1D5DB',
              shadowColor: '#000',
              shadowOpacity: 0.15,
              shadowRadius: 3,
              shadowOffset: { width: 0, height: 1 },
              elevation: 3,
            }}
          />
        ))}
      </View>
    </View>
  );
}
