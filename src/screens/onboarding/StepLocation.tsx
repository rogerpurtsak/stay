import { useState, useEffect } from 'react';
import { View, Text, TouchableOpacity, TextInput, ActivityIndicator } from 'react-native';
import * as Location from 'expo-location';
import { Ionicons } from '@expo/vector-icons';
import { OnboardingData } from './OnboardingScreen';

type Props = {
  onNext: (data: Partial<OnboardingData>) => void;
  /** Pre-filled values when the step is reused to edit an existing trip. */
  initial?: Partial<OnboardingData>;
  submitLabel?: string;
};

type Suggestion = {
  placeId: string;
  label: string;
  latitude: number;
  longitude: number;
};

type Place = { label: string; latitude: number; longitude: number };

function formatPlace(result: any): string {
  const addr = result.address ?? {};
  const city = addr.city || addr.town || addr.village || addr.municipality || addr.county || result.name;
  const country = addr.country ?? '';
  return country ? `${city}, ${country}` : city;
}

const NOMINATIM_HEADERS = {
  'User-Agent': 'StayApp/1.0',
  'Accept-Language': 'en',
};

export default function StepLocation({ onNext, initial, submitLabel = 'Next' }: Props) {
  const start: Place | null =
    initial?.location && initial.latitude != null && initial.longitude != null
      ? { label: initial.location, latitude: initial.latitude, longitude: initial.longitude }
      : null;
  const [query, setQuery] = useState(start?.label ?? '');
  const [committed, setCommitted] = useState(start?.label ?? '');
  const [place, setPlace] = useState<Place | null>(start);
  const [suggestions, setSuggestions] = useState<Suggestion[]>([]);
  const [searching, setSearching] = useState(false);
  const [locating, setLocating] = useState(false);

  useEffect(() => {
    const trimmed = query.trim();
    if (!trimmed || trimmed === committed) {
      setSuggestions([]);
      return;
    }
    const timer = setTimeout(async () => {
      setSearching(true);
      try {
        const res = await fetch(
          `https://nominatim.openstreetmap.org/search?q=${encodeURIComponent(trimmed)}&format=json&addressdetails=1&limit=6`,
          { headers: NOMINATIM_HEADERS }
        );
        const data: any[] = await res.json();
        const seen = new Set<string>();
        const results: Suggestion[] = [];
        for (const r of data) {
          const label = formatPlace(r);
          const latitude = Number(r.lat);
          const longitude = Number(r.lon);
          // a suggestion without usable coordinates cannot be searched, so it is not offered
          if (!Number.isFinite(latitude) || !Number.isFinite(longitude)) continue;
          if (!seen.has(label)) {
            seen.add(label);
            results.push({ placeId: String(r.place_id), label, latitude, longitude });
          }
        }
        setSuggestions(results);
      } catch {
        setSuggestions([]);
      } finally {
        setSearching(false);
      }
    }, 300);
    return () => clearTimeout(timer);
  }, [query, committed]);

  const select = (p: Place) => {
    setQuery(p.label);
    setCommitted(p.label);
    setPlace(p);
    setSuggestions([]);
  };

  const handleUseLocation = async () => {
    setLocating(true);
    try {
      const { status } = await Location.requestForegroundPermissionsAsync();
      if (status !== 'granted') return;
      const pos = await Location.getCurrentPositionAsync({ accuracy: Location.Accuracy.Balanced });
      const res = await fetch(
        `https://nominatim.openstreetmap.org/reverse?lat=${pos.coords.latitude}&lon=${pos.coords.longitude}&format=json&zoom=10`,
        { headers: NOMINATIM_HEADERS }
      );
      const data = await res.json();
      const label = formatPlace(data);
      select({ label, latitude: pos.coords.latitude, longitude: pos.coords.longitude });
    } catch {
    } finally {
      setLocating(false);
    }
  };

  const canProceed = committed.trim().length > 0 && place !== null;

  return (
    <View className="flex-1">
      <Text className="text-3xl font-bold mb-2">Where to?</Text>
      <Text className="text-gray-500 mb-6">Search for a city or region and pick it from the list</Text>

      <TouchableOpacity
        onPress={handleUseLocation}
        disabled={locating}
        className="flex-row items-center gap-2 mb-4 py-3 px-4 rounded-xl border border-gray-200"
      >
        {locating
          ? <ActivityIndicator size="small" color="#374151" />
          : <Ionicons name="location-outline" size={18} color="#374151" />}
        <Text className="text-sm font-medium text-gray-700">Use current location</Text>
      </TouchableOpacity>

      <View>
        <View className="flex-row items-center border border-gray-200 rounded-xl px-4">
          <TextInput
            className="flex-1 py-3 text-base"
            placeholder="e.g. Tallinn, Barcelona..."
            value={query}
            onChangeText={text => { setQuery(text); setCommitted(''); setPlace(null); }}
            autoCapitalize="words"
            autoCorrect={false}
          />
          {searching
            ? <ActivityIndicator size="small" color="#9CA3AF" />
            : query.length > 0
              ? <TouchableOpacity onPress={() => { setQuery(''); setCommitted(''); setPlace(null); setSuggestions([]); }}>
                  <Ionicons name="close-circle" size={18} color="#9CA3AF" />
                </TouchableOpacity>
              : null}
        </View>

        {suggestions.length > 0 && (
          <View className="bg-white border border-gray-100 rounded-xl mt-1 overflow-hidden" style={{ elevation: 4, shadowColor: '#000', shadowOpacity: 0.06, shadowRadius: 8, shadowOffset: { width: 0, height: 2 } }}>
            {suggestions.map((s, i) => (
              <TouchableOpacity
                key={s.placeId}
                onPress={() => select({ label: s.label, latitude: s.latitude, longitude: s.longitude })}
                className={`px-4 py-3 flex-row items-center gap-3 ${i > 0 ? 'border-t border-gray-50' : ''}`}
                activeOpacity={0.7}
              >
                <Ionicons name="location-outline" size={15} color="#9CA3AF" />
                <Text className="flex-1 text-base text-gray-800" numberOfLines={1}>{s.label}</Text>
              </TouchableOpacity>
            ))}
          </View>
        )}
      </View>

      <View className="flex-1" />

      <TouchableOpacity
        onPress={() => place && onNext({ location: committed.trim(), latitude: place.latitude, longitude: place.longitude })}
        disabled={!canProceed}
        className={`py-4 rounded-2xl items-center ${canProceed ? 'bg-black' : 'bg-gray-200'}`}
      >
        <Text className={`font-semibold text-base ${canProceed ? 'text-white' : 'text-gray-400'}`}>
          {submitLabel}
        </Text>
      </TouchableOpacity>
    </View>
  );
}
