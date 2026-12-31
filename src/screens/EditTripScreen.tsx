import { useEffect, useState } from 'react';
import { View, Text, TouchableOpacity, ActivityIndicator, Alert } from 'react-native';
import { useNavigation, useRoute, RouteProp } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { Ionicons } from '@expo/vector-icons';
import { RootStackParamList } from '../../App';
import { apiClient } from '../api/client';
import { TripDetail, TripDraft, TripUpdateResponse } from '../trips/types';
import { diffTrip, draftOf, isTripDeleted, TRIP_DELETED_MESSAGE } from '../trips/tripEdit';
import { homeState } from '../auth/authFlow';
import StepDates from './onboarding/StepDates';
import StepGuests from './onboarding/StepGuests';
import StepLocation from './onboarding/StepLocation';
import StepRadius from './onboarding/StepRadius';

type Field = 'dates' | 'location' | 'guests' | 'radius';

function formatDate(iso: string) {
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' });
}

function Row({ label, value, onPress }: { label: string; value: string; onPress: () => void }) {
  return (
    <TouchableOpacity onPress={onPress} className="flex-row items-center justify-between py-4 border-b border-gray-100">
      <View className="flex-1 mr-4">
        <Text className="text-xs text-gray-400 mb-1">{label}</Text>
        <Text className="font-semibold text-base" numberOfLines={1}>{value}</Text>
      </View>
      <Ionicons name="chevron-forward" size={18} color="#9CA3AF" />
    </TouchableOpacity>
  );
}

/**
 * Owner edits the trip with the same steps as onboarding, one field at a time. Changing dates, destination or
 * guests resets everyone's votes (prices and rooms all change), so that is confirmed first.
 */
export default function EditTripScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { tripId } = useRoute<RouteProp<RootStackParamList, 'EditTrip'>>().params;
  const [original, setOriginal] = useState<TripDraft | null>(null);
  const [draft, setDraft] = useState<TripDraft | null>(null);
  const [editing, setEditing] = useState<Field | null>(null);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    apiClient.get<TripDetail>(`/api/trips/${tripId}`)
      .then(t => { setOriginal(draftOf(t)); setDraft(draftOf(t)); })
      .catch(e => setError(isTripDeleted(e) ? TRIP_DELETED_MESSAGE : e?.message ?? 'Couldn’t load the trip.'));
  }, [tripId]);

  if (!draft || !original) {
    return (
      <View className="flex-1 bg-white items-center justify-center px-6">
        {error ? <Text className="text-gray-500 text-center mb-4">{error}</Text> : <ActivityIndicator size="large" />}
        {error ? (
          <TouchableOpacity onPress={() => navigation.goBack()}><Text className="text-gray-400">← Back</Text></TouchableOpacity>
        ) : null}
      </View>
    );
  }

  const apply = (update: Partial<TripDraft>) => {
    setDraft({ ...draft, ...update });
    setEditing(null);
  };

  if (editing) {
    const initial = {
      startDate: draft.startDate, endDate: draft.endDate, guests: draft.guests, radiusKm: draft.radiusKm,
      location: draft.locationName, latitude: draft.latitude ?? undefined, longitude: draft.longitude ?? undefined,
    };
    return (
      <View className="flex-1 bg-white px-6 pt-14">
        <TouchableOpacity onPress={() => setEditing(null)} className="mb-6">
          <Text className="text-gray-400 text-base">← Back</Text>
        </TouchableOpacity>
        <View className="flex-1 pb-8">
          {editing === 'dates' && (
            <StepDates initial={initial} submitLabel="Done" onNext={d => apply({ startDate: d.startDate!, endDate: d.endDate! })} />
          )}
          {editing === 'location' && (
            <StepLocation initial={initial} submitLabel="Done"
              onNext={d => apply({ locationName: d.location!, latitude: d.latitude ?? null, longitude: d.longitude ?? null })} />
          )}
          {editing === 'guests' && <StepGuests initial={initial} submitLabel="Done" onNext={d => apply({ guests: d.guests! })} />}
          {editing === 'radius' && <StepRadius initial={initial} submitLabel="Done" onNext={d => apply({ radiusKm: d.radiusKm! })} />}
        </View>
      </View>
    );
  }

  const { patch, resetsVotes, changed } = diffTrip(original, draft);

  const submit = async () => {
    setSaving(true);
    setError('');
    try {
      await apiClient.patch<TripUpdateResponse>(`/api/trips/${tripId}`, patch);
      navigation.goBack();                         // Trip Room reloads on focus
    } catch (e: any) {
      if (isTripDeleted(e)) { navigation.reset(homeState()); return; }
      setError(e?.message ?? 'Couldn’t save the changes. Try again.');
    } finally {
      setSaving(false);
    }
  };

  const save = () => {
    if (!changed) { navigation.goBack(); return; }
    if (!resetsVotes) { submit(); return; }
    Alert.alert(
      'Reset everyone’s votes?',
      'New dates, destination or guests mean new prices and rooms, so the group starts swiping again from scratch. Likes and matches are cleared.',
      [
        { text: 'Cancel', style: 'cancel' },
        { text: 'Save and reset', style: 'destructive', onPress: submit },
      ],
    );
  };

  return (
    <View className="flex-1 bg-white px-6 pt-14">
      <TouchableOpacity onPress={() => navigation.goBack()} className="mb-6">
        <Text className="text-gray-400 text-base">← Cancel</Text>
      </TouchableOpacity>
      <Text className="text-3xl font-bold mb-6">Edit trip</Text>

      <Row label="Dates" value={`${formatDate(draft.startDate)} – ${formatDate(draft.endDate)}`} onPress={() => setEditing('dates')} />
      <Row label="Destination" value={draft.locationName} onPress={() => setEditing('location')} />
      <Row label="Guests" value={String(draft.guests)} onPress={() => setEditing('guests')} />
      <Row label="Search radius" value={`${draft.radiusKm} km`} onPress={() => setEditing('radius')} />

      <View className="flex-1" />
      {changed && resetsVotes && (
        <Text className="text-amber-700 text-sm mb-3">Saving these changes resets everyone’s votes and matches.</Text>
      )}
      {error ? <Text className="text-red-500 text-sm mb-3">{error}</Text> : null}
      <TouchableOpacity
        onPress={save}
        disabled={saving}
        className={`py-4 rounded-2xl items-center mb-10 ${changed ? 'bg-black' : 'bg-gray-200'}`}
        style={{ opacity: saving ? 0.7 : 1 }}
      >
        {saving
          ? <ActivityIndicator color="white" />
          : <Text className={`font-semibold text-base ${changed ? 'text-white' : 'text-gray-400'}`}>Save changes</Text>}
      </TouchableOpacity>
    </View>
  );
}
