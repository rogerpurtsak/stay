import { useState, useCallback } from 'react';
import { View, Text, TouchableOpacity, ScrollView, Image, ActivityIndicator } from 'react-native';
import { useNavigation, useFocusEffect } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../App';
import { useAuth } from '../auth/AuthContext';
import { apiClient } from '../api/client';
import { galleryUrls } from '../stays/format';
import { Stay } from '../stays/types';
import { StayPrice } from '../components/StayPrice';

type UserTrip = { tripId: string; locationName: string };
type StayCard = Stay;
type MemberLiked = { memberId: string; displayName: string; isGuest: boolean; likedStays: StayCard[] };
type TripLikes = { trip: UserTrip; stays: StayCard[] };

export default function ProfileScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { user, logout } = useAuth();
  const [tripLikes, setTripLikes] = useState<TripLikes[]>([]);
  const [loadingLikes, setLoadingLikes] = useState(true);

  useFocusEffect(useCallback(() => {
    if (!user) return;
    setLoadingLikes(true);
    const fetchAll = async () => {
      const trips = await apiClient.get<UserTrip[]>('/api/users/me/trips');
      const results = await Promise.all(
        trips.map(async trip => {
          const members = await apiClient.get<MemberLiked[]>(`/api/trips/${trip.tripId}/member-liked`);
          const me = members.find(m => m.memberId === user.userId);
          return { trip, stays: me?.likedStays ?? [] };
        })
      );
      setTripLikes(results);
    };
    fetchAll().catch(() => {}).finally(() => setLoadingLikes(false));
  }, [user]));

  const handleLogout = async () => {
    await logout();
    navigation.navigate('Home');
  };

  const totalLiked = tripLikes.reduce((sum, t) => sum + t.stays.length, 0);

  return (
    <ScrollView className="flex-1 bg-white">
      <View className="px-6 pt-14 pb-4">
        <Text className="text-2xl font-bold">Profile</Text>
      </View>

      {/* User card */}
      <View className="mx-6 bg-gray-50 rounded-2xl p-5 mb-6 flex-row items-center gap-4">
        <View className="w-14 h-14 rounded-full bg-black items-center justify-center">
          <Text className="text-white text-xl font-bold">
            {user?.displayName?.[0]?.toUpperCase() ?? '?'}
          </Text>
        </View>
        <View className="flex-1">
          <Text className="text-xl font-bold">{user?.displayName}</Text>
          <Text className="text-gray-400 text-sm mt-0.5">{totalLiked} liked stays</Text>
        </View>
      </View>

      {/* Liked stays across all trips */}
      <View className="px-6 mb-6">
        <Text className="text-lg font-bold mb-4">Liked stays</Text>
        {loadingLikes ? (
          <ActivityIndicator />
        ) : tripLikes.every(t => t.stays.length === 0) ? (
          <Text className="text-gray-400">No liked stays yet. Start swiping!</Text>
        ) : (
          tripLikes
            .filter(t => t.stays.length > 0)
            .map(({ trip, stays }) => (
              <View key={trip.tripId} className="mb-6">
                <Text className="text-xs font-semibold text-gray-400 uppercase tracking-widest mb-3">
                  {trip.locationName}
                </Text>
                <ScrollView horizontal showsHorizontalScrollIndicator={false}>
                  {stays.map(stay => (
                    <View key={stay.id} className="mr-3 w-40">
                      {galleryUrls(stay)[0] ? (
                        <Image
                          source={{ uri: galleryUrls(stay)[0] }}
                          className="w-40 h-28 rounded-xl mb-2"
                          resizeMode="cover"
                        />
                      ) : (
                        <View className="w-40 h-28 rounded-xl mb-2 bg-gray-100" />
                      )}
                      <Text className="font-semibold text-sm" numberOfLines={1}>{stay.name}</Text>
                      <StayPrice stay={stay} compact />
                    </View>
                  ))}
                </ScrollView>
              </View>
            ))
        )}
      </View>

      {/* Actions */}
      <View className="mx-6 gap-3 mb-12">
        <TouchableOpacity
          onPress={() => navigation.navigate('Onboarding')}
          className="flex-row items-center justify-between bg-gray-50 rounded-2xl px-5 py-4"
        >
          <Text className="font-semibold text-base">Create new trip</Text>
          <Text className="text-gray-400">→</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={handleLogout}
          className="py-4 rounded-2xl items-center border border-red-100"
        >
          <Text className="text-red-500 font-semibold text-base">Log out</Text>
        </TouchableOpacity>
      </View>
    </ScrollView>
  );
}
