import { useState, useCallback } from 'react';
import { View, Text, TouchableOpacity, ScrollView, ActivityIndicator } from 'react-native';
import { useNavigation, useFocusEffect } from '@react-navigation/native';
import { Ionicons } from '@expo/vector-icons';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../App';
import { apiClient } from '../api/client';

type UserTrip = {
  tripId: string;
  locationName: string;
  startDate: string;
  endDate: string;
  guests: number;
};

function formatDate(iso: string) {
  return new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' });
}

export default function SwipePickerScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const [trips, setTrips] = useState<UserTrip[]>([]);
  const [loading, setLoading] = useState(true);

  useFocusEffect(useCallback(() => {
    setLoading(true);
    apiClient.get<UserTrip[]>('/api/users/me/trips')
      .then(setTrips)
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []));

  if (loading) {
    return (
      <View className="flex-1 bg-white items-center justify-center">
        <ActivityIndicator size="large" />
      </View>
    );
  }

  return (
    <View className="flex-1 bg-white">
      <View className="px-6 pt-14 pb-4">
        <Text className="text-2xl font-bold">Which trip?</Text>
        <Text className="text-gray-400 mt-1">Pick a trip to swipe stays for</Text>
      </View>

      {trips.length === 0 ? (
        <View className="flex-1 items-center justify-center px-6">
          <Ionicons name="airplane-outline" size={52} color="#D1D5DB" />
          <Text className="text-lg font-bold mt-4 mb-2">No trips yet</Text>
          <Text className="text-gray-500 text-center mb-6">
            Create a trip first to start swiping stays.
          </Text>
          <TouchableOpacity
            onPress={() => navigation.navigate('Onboarding')}
            className="bg-black px-8 py-4 rounded-2xl"
          >
            <Text className="text-white font-semibold">Create a trip</Text>
          </TouchableOpacity>
        </View>
      ) : (
        <ScrollView className="px-6">
          {trips.map(trip => (
            <TouchableOpacity
              key={trip.tripId}
              onPress={() => navigation.navigate('Swipe', { tripId: trip.tripId })}
              activeOpacity={0.8}
              className="bg-gray-50 rounded-2xl p-5 mb-3 flex-row items-center justify-between"
            >
              <View className="flex-1 mr-3">
                <Text className="font-bold text-base" numberOfLines={1}>{trip.locationName}</Text>
                <Text className="text-gray-400 text-sm mt-0.5">
                  {formatDate(trip.startDate)} – {formatDate(trip.endDate)} · {trip.guests} guests
                </Text>
              </View>
              <Text className="text-gray-300 text-xl">→</Text>
            </TouchableOpacity>
          ))}
          <View className="h-8" />
        </ScrollView>
      )}
    </View>
  );
}
