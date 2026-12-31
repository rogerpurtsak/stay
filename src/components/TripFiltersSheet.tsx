import { useEffect, useMemo, useState } from 'react';
import { Modal, View, Text, TouchableOpacity, Pressable, ActivityIndicator } from 'react-native';
import { apiClient } from '../api/client';
import { TripFilters, TripSort } from '../trips/types';
import { STAR_OPTIONS, starsLabel } from '../trips/tripEdit';
import {
  BudgetFilter, PriceList, budgetRangeLabel, countInBudget, filterToSelection, histogram, selectionToFilter, sliderScale,
} from '../trips/priceRange';
import { RangeSlider } from './RangeSlider';

function Chip({ label, selected, onPress }: { label: string; selected: boolean; onPress: () => void }) {
  return (
    <TouchableOpacity
      onPress={onPress}
      className={`px-4 py-2 rounded-full border ${selected ? 'bg-black border-black' : 'border-gray-200'}`}
    >
      <Text className={`text-sm font-medium ${selected ? 'text-white' : 'text-gray-700'}`}>{label}</Text>
    </TouchableOpacity>
  );
}

const NO_BUDGET: BudgetFilter = { minPricePerPerson: null, maxPricePerPerson: null };

/**
 * Shared deck filters (any member). Everyone in the trip swipes the same filtered deck; votes are kept,
 * filtered-out stays are just not shown while swiping. The budget is a range per person per night over the
 * trip's own prices.
 */
export function TripFiltersSheet({ tripId, guests, visible, filters, onClose, onSave }: {
  tripId: string;
  guests: number;
  visible: boolean;
  filters: TripFilters;
  onClose: () => void;
  onSave: (f: Omit<TripFilters, 'currency'>) => Promise<void>;
}) {
  const [budget, setBudget] = useState<BudgetFilter>(NO_BUDGET);
  const [stars, setStars] = useState(filters.minStars);
  const [sort, setSort] = useState<TripSort>(filters.sort);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');
  const [prices, setPrices] = useState<PriceList | null>(null);
  const [pricesState, setPricesState] = useState<'loading' | 'ready' | 'failed'>('loading');
  const [selection, setSelection] = useState<[number, number] | null>(null);

  const savedBudget: BudgetFilter = { minPricePerPerson: filters.minPricePerPerson, maxPricePerPerson: filters.maxPricePerPerson };

  useEffect(() => {
    if (!visible) return;
    setBudget(savedBudget);
    setStars(filters.minStars);
    setSort(filters.sort);
    setError('');
    setSelection(null);
    setPricesState('loading');
    let cancelled = false;
    apiClient.get<PriceList>(`/api/trips/${tripId}/stays/prices`)
      .then(p => { if (!cancelled) { setPrices(p); setPricesState('ready'); } })
      .catch(() => { if (!cancelled) setPricesState('failed'); });
    return () => { cancelled = true; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [visible, filters, tripId]);

  const scale = useMemo(() => (prices ? sliderScale(prices.prices) : null), [prices]);
  const bars = useMemo(() => (prices && scale ? histogram(prices.prices, scale) : []), [prices, scale]);
  // handles start at the saved budget; the budget only changes once a handle is moved
  const [low, high] = selection ?? (scale ? filterToSelection(savedBudget, scale) : [0, 0]);

  const moveHandles = (lo: number, hi: number) => {
    if (!scale) return;
    setSelection([lo, hi]);
    setBudget(selectionToFilter(lo, hi, scale));
  };

  const currency = prices?.currency ?? filters.currency;
  const matching = prices ? countInBudget(prices.prices, budget) : null;

  const save = async () => {
    setSaving(true);
    setError('');
    try {
      await onSave({ ...budget, minStars: stars, sort });
      onClose();
    } catch (e: any) {
      setError(e?.message ?? 'Couldn’t save the filters. Try again.');
    } finally {
      setSaving(false);
    }
  };

  const clearAll = () => {
    setBudget(NO_BUDGET);
    if (scale) setSelection([scale.min, scale.max]);
    setStars(null);
    setSort('RECOMMENDED');
  };

  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onClose}>
      <Pressable onPress={onClose} style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.35)', justifyContent: 'flex-end' }}>
        <Pressable onPress={() => {}} className="bg-white rounded-t-3xl px-6 pt-6 pb-10">
          <Text className="text-xl font-bold mb-1">Filters</Text>
          <Text className="text-gray-500 text-sm mb-6">Shared with everyone in this trip. Votes are kept.</Text>

          <View className="flex-row items-baseline justify-between mb-1">
            <Text className="font-semibold">Budget per person / night</Text>
            <Text className="font-semibold">
              {budgetRangeLabel(budget, currency)}
            </Text>
          </View>
          <Text className="text-gray-400 text-xs mb-3">
            Total price ÷ nights ÷ {guests} {guests === 1 ? 'guest' : 'guests'}
          </Text>
          <View className="mb-6">
            {pricesState === 'loading' && (
              <View style={{ height: 84 }} className="items-center justify-center"><ActivityIndicator /></View>
            )}
            {pricesState === 'failed' && (
              <Text className="text-gray-400 text-sm">Couldn’t load prices. Close and try again.</Text>
            )}
            {pricesState === 'ready' && !scale && (
              <Text className="text-gray-400 text-sm">No current prices for this trip yet, so there is nothing to set a budget on.</Text>
            )}
            {pricesState === 'ready' && scale && prices && (
              <>
                <RangeSlider scale={scale} low={low} high={high} bars={bars} onChange={moveHandles} />
                <Text className="text-gray-400 text-xs mt-2">
                  {matching} of {prices.prices.length} priced stays
                </Text>
              </>
            )}
          </View>

          <Text className="font-semibold mb-3">Stars</Text>
          <View className="flex-row flex-wrap gap-2 mb-6">
            {STAR_OPTIONS.map(s => (
              <Chip key={String(s)} label={starsLabel(s)} selected={stars === s} onPress={() => setStars(s)} />
            ))}
          </View>

          <Text className="font-semibold mb-3">Order</Text>
          <View className="flex-row flex-wrap gap-2 mb-8">
            <Chip label="Recommended" selected={sort === 'RECOMMENDED'} onPress={() => setSort('RECOMMENDED')} />
            <Chip label="Cheapest first" selected={sort === 'PRICE_ASC'} onPress={() => setSort('PRICE_ASC')} />
          </View>

          {error ? <Text className="text-red-500 text-sm mb-3">{error}</Text> : null}
          <TouchableOpacity onPress={save} disabled={saving} className="bg-black py-4 rounded-2xl items-center mb-2" style={{ opacity: saving ? 0.7 : 1 }}>
            {saving ? <ActivityIndicator color="white" /> : <Text className="text-white font-semibold text-base">Show stays</Text>}
          </TouchableOpacity>
          <TouchableOpacity onPress={clearAll} className="py-3 items-center">
            <Text className="text-gray-400">Clear all</Text>
          </TouchableOpacity>
        </Pressable>
      </Pressable>
    </Modal>
  );
}
