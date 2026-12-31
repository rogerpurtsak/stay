import { useEffect, useState } from 'react';
import { Modal, View, Text, TouchableOpacity, Pressable, ActivityIndicator } from 'react-native';
import { TripFilters, TripSort } from '../trips/types';
import { BUDGET_OPTIONS, STAR_OPTIONS, budgetLabel, starsLabel } from '../trips/tripEdit';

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

/**
 * Shared deck filters (any member). Everyone in the trip swipes the same filtered deck; votes are kept,
 * filtered-out stays are just not shown while swiping.
 */
export function TripFiltersSheet({ visible, filters, onClose, onSave }: {
  visible: boolean;
  filters: TripFilters;
  onClose: () => void;
  onSave: (f: Pick<TripFilters, 'maxPricePerNight' | 'minStars' | 'sort'>) => Promise<void>;
}) {
  const [budget, setBudget] = useState(filters.maxPricePerNight);
  const [stars, setStars] = useState(filters.minStars);
  const [sort, setSort] = useState<TripSort>(filters.sort);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!visible) return;
    setBudget(filters.maxPricePerNight);
    setStars(filters.minStars);
    setSort(filters.sort);
    setError('');
  }, [visible, filters]);

  // an existing custom budget stays selectable
  const budgets = BUDGET_OPTIONS.includes(filters.maxPricePerNight) ? BUDGET_OPTIONS : [...BUDGET_OPTIONS, filters.maxPricePerNight];

  const save = async () => {
    setSaving(true);
    setError('');
    try {
      await onSave({ maxPricePerNight: budget, minStars: stars, sort });
      onClose();
    } catch (e: any) {
      setError(e?.message ?? 'Couldn’t save the filters. Try again.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onClose}>
      <Pressable onPress={onClose} style={{ flex: 1, backgroundColor: 'rgba(0,0,0,0.35)', justifyContent: 'flex-end' }}>
        <Pressable onPress={() => {}} className="bg-white rounded-t-3xl px-6 pt-6 pb-10">
          <Text className="text-xl font-bold mb-1">Filters</Text>
          <Text className="text-gray-500 text-sm mb-6">Shared with everyone in this trip. Votes are kept.</Text>

          <Text className="font-semibold mb-3">Budget per night</Text>
          <View className="flex-row flex-wrap gap-2 mb-6">
            {budgets.map(b => (
              <Chip key={String(b)} label={budgetLabel(b, filters.currency)} selected={budget === b} onPress={() => setBudget(b)} />
            ))}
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
          <TouchableOpacity
            onPress={() => { setBudget(null); setStars(null); setSort('RECOMMENDED'); }}
            className="py-3 items-center"
          >
            <Text className="text-gray-400">Clear all</Text>
          </TouchableOpacity>
        </Pressable>
      </Pressable>
    </Modal>
  );
}
