import { useState, useCallback } from 'react';
import {
  View,
  Text,
  ScrollView,
  TouchableOpacity,
  ActivityIndicator,
  RefreshControl,
  Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useNavigation, useFocusEffect } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../App';
import { apiClient } from '../api/client';
import { Snackbar } from '../components/Snackbar';

type UserTrip = {
  tripId: string;
  inviteCode: string;
  locationName: string;
  startDate: string;
  endDate: string;
  guests: number;
  isCreator: boolean;
  memberCount: number;
};

function formatDate(iso: string) {
  const d = new Date(iso);
  return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' });
}

function TripCard({
  trip,
  onOpen,
  onLeave,
}: {
  trip: UserTrip;
  onOpen: () => void;
  onLeave?: () => void;
}) {
  return (
    <TouchableOpacity
      onPress={onOpen}
      activeOpacity={0.8}
      className="bg-gray-50 rounded-2xl p-4 mb-3"
    >
      <View className="flex-row justify-between items-start mb-2">
        <Text className="font-bold text-base flex-1 mr-2" numberOfLines={1}>
          {trip.locationName}
        </Text>
        <View className="bg-gray-200 px-2 py-0.5 rounded-full">
          <Text className="text-xs text-gray-500">
            {trip.memberCount} {trip.memberCount === 1 ? 'member' : 'members'}
          </Text>
        </View>
      </View>
      <Text className="text-gray-500 text-sm mb-3">
        {formatDate(trip.startDate)} – {formatDate(trip.endDate)} · {trip.guests} guests
      </Text>
      <View className="flex-row gap-2">
        <TouchableOpacity
          onPress={onOpen}
          className="flex-1 py-2 rounded-xl bg-black items-center"
        >
          <Text className="text-white text-xs font-semibold">Open</Text>
        </TouchableOpacity>
        {onLeave && (
          <TouchableOpacity
            onPress={onLeave}
            className="px-4 py-2 rounded-xl border border-gray-200 items-center"
          >
            <Text className="text-gray-400 text-xs">Leave</Text>
          </TouchableOpacity>
        )}
      </View>
    </TouchableOpacity>
  );
}

export default function MyTripsScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const [trips, setTrips] = useState<UserTrip[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState(false);
  const [toast, setToast] = useState<{ message: string; id: number } | null>(null);

  const load = useCallback(async () => {
    const data = await apiClient.get<UserTrip[]>('/api/users/me/trips');
    setTrips(data);
  }, []);

  useFocusEffect(useCallback(() => {
    setLoading(true);
    setError(false);
    load().catch(() => setError(true)).finally(() => setLoading(false));
  }, [load]));

  const handleRefresh = async () => {
    setRefreshing(true);
    await load().then(() => setError(false)).catch(() => setError(true));
    setRefreshing(false);
  };

  const handleLeave = (trip: UserTrip) => {
    Alert.alert(
      'Leave trip?',
      `You'll be removed from the ${trip.locationName} trip.`,
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Leave',
          style: 'destructive',
          onPress: async () => {
            try {
              await apiClient.delete(`/api/trips/${trip.tripId}/members/me`);
              setTrips(prev => prev.filter(t => t.tripId !== trip.tripId));
              setToast({ message: 'Left trip', id: Date.now() });
            } catch (e: any) {
              Alert.alert('Error', e?.message ?? 'Could not leave trip. Try again.');
            }
          },
        },
      ]
    );
  };

  if (loading) {
    return (
      <View className="flex-1 items-center justify-center bg-white">
        <ActivityIndicator size="large" />
      </View>
    );
  }

  if (error && trips.length === 0) {
    return (
      <View className="flex-1 items-center justify-center bg-white px-6">
        <Ionicons name="cloud-offline-outline" size={52} color="#D1D5DB" />
        <Text className="text-xl font-bold mt-4 mb-2">Couldn't load your trips</Text>
        <Text className="text-gray-500 text-center mb-6">Check your connection and try again.</Text>
        <TouchableOpacity
          onPress={() => {
            setLoading(true);
            setError(false);
            load().catch(() => setError(true)).finally(() => setLoading(false));
          }}
          className="bg-black px-8 py-4 rounded-2xl"
        >
          <Text className="text-white font-semibold">Try again</Text>
        </TouchableOpacity>
      </View>
    );
  }

  const created = trips.filter(t => t.isCreator);
  const joined = trips.filter(t => !t.isCreator);

  return (
    <View className="flex-1 bg-white">
      <ScrollView
        className="flex-1"
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} />}
      >
        <View className="px-6 pt-14 pb-4">
          <Text className="text-2xl font-bold">My Trips</Text>
        </View>

        {trips.length === 0 ? (
          <View className="items-center justify-center px-6 pt-20">
            <Ionicons name="bag-outline" size={52} color="#D1D5DB" />
            <Text className="text-xl font-bold mt-4 mb-2">No trips yet</Text>
            <Text className="text-gray-500 text-center">Create or join a trip to get started.</Text>
            <TouchableOpacity
              onPress={() => navigation.navigate('Onboarding')}
              className="mt-6 bg-black px-8 py-4 rounded-2xl"
            >
              <Text className="text-white font-semibold">Create a trip</Text>
            </TouchableOpacity>
            <TouchableOpacity
              onPress={() => navigation.navigate('JoinTrip')}
              className="mt-3 px-8 py-4 rounded-2xl border border-gray-200"
            >
              <Text className="font-semibold">Join with a code</Text>
            </TouchableOpacity>
          </View>
        ) : (
          <View className="px-6">
            {created.length > 0 && (
              <View className="mb-6">
                <Text className="text-lg font-bold mb-3">Created by me ({created.length})</Text>
                {created.map(trip => (
                  <TripCard
                    key={trip.tripId}
                    trip={trip}
                    onOpen={() => navigation.navigate('TripRoom', { tripId: trip.tripId })}
                  />
                ))}
              </View>
            )}

            {joined.length > 0 && (
              <View className="mb-6">
                <Text className="text-lg font-bold mb-3">Joined trips ({joined.length})</Text>
                {joined.map(trip => (
                  <TripCard
                    key={trip.tripId}
                    trip={trip}
                    onOpen={() => navigation.navigate('TripRoom', { tripId: trip.tripId })}
                    onLeave={() => handleLeave(trip)}
                  />
                ))}
              </View>
            )}
          </View>
        )}

        <View className="h-8" />
      </ScrollView>

      {toast && <Snackbar key={toast.id} message={toast.message} />}
    </View>
  );
}
