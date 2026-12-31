import { useState, useCallback } from 'react';
import { View, Text, TouchableOpacity } from 'react-native';
import { useNavigation, useFocusEffect } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../App';
import { useAuth } from '../auth/AuthContext';
import { apiClient } from '../api/client';

export default function HomeTabScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { user } = useAuth();
  const [tripCount, setTripCount] = useState<number | null>(null);

  useFocusEffect(useCallback(() => {
    if (!user) return;
    apiClient.get<{ tripId: string }[]>('/api/users/me/trips')
      .then(trips => setTripCount(trips.length))
      .catch(() => setTripCount(0));
  }, [user]));

  return (
    <View className="flex-1 bg-white px-6">
      <View className="pt-14 pb-8">
        <Text className="text-3xl font-bold">Hey, {user?.displayName}</Text>
        <Text className="text-gray-400 mt-1 text-base">
          {tripCount === null
            ? ''
            : tripCount === 0
            ? 'No trips yet'
            : `${tripCount} ${tripCount === 1 ? 'trip' : 'trips'}`}
        </Text>
      </View>

      <View className="gap-3">
        <TouchableOpacity
          onPress={() => navigation.navigate('Onboarding')}
          className="bg-black py-4 rounded-2xl items-center"
        >
          <Text className="text-white font-semibold text-base">
            {tripCount === 0 ? 'Create your first trip' : 'Create a trip'}
          </Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('JoinTrip')}
          className="py-4 rounded-2xl border border-gray-200 items-center"
        >
          <Text className="font-semibold text-base">Join a trip</Text>
        </TouchableOpacity>
      </View>
    </View>
  );
}
