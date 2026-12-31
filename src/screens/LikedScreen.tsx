import { useState, useCallback } from 'react';
import {
  View,
  Text,
  Image,
  TouchableOpacity,
  ScrollView,
  ActivityIndicator,
  StyleSheet,
  RefreshControl,
} from 'react-native';
import { useRoute, RouteProp, useNavigation, useFocusEffect } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../App';
import { apiClient } from '../api/client';
import { galleryUrls } from '../stays/format';
import { Stay, StayDetailModal } from '../components/StayDetailModal';
import { StayPrice } from '../components/StayPrice';
import { canBook } from '../stays/format';
import { openStayBooking } from '../stays/bookingLink';

type LikedRoute = RouteProp<RootStackParamList, 'Liked'>;

export default function LikedScreen() {
  const route = useRoute<LikedRoute>();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { tripId } = route.params;

  const [stays, setStays] = useState<Stay[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState(false);
  const [detailStay, setDetailStay] = useState<Stay | null>(null);

  const load = useCallback(async () => {
    const data = await apiClient.get<Stay[]>(`/api/trips/${tripId}/liked`);
    setStays(data);
  }, [tripId]);

  useFocusEffect(useCallback(() => {
    setLoading(true);
    setError(false);
    load().catch(() => setError(true)).finally(() => setLoading(false));
  }, [load]));

  const handleRefresh = async () => {
    setRefreshing(true);
    await load().catch(() => {});
    setRefreshing(false);
  };

  const handleRemove = async (stayId: string) => {
    await apiClient.delete(`/api/trips/${tripId}/liked/${stayId}`);
    setStays(prev => prev.filter(s => s.id !== stayId));
  };

  if (loading) {
    return (
      <View className="flex-1 items-center justify-center bg-white">
        <ActivityIndicator size="large" />
      </View>
    );
  }

  if (error) {
    return (
      <View className="flex-1 items-center justify-center bg-white px-6">
        <Text className="text-4xl mb-4">⚠️</Text>
        <Text className="text-xl font-bold mb-2">Something went wrong</Text>
        <TouchableOpacity
          onPress={() => { setLoading(true); setError(false); load().catch(() => setError(true)).finally(() => setLoading(false)); }}
          className="mt-4 bg-black px-8 py-3 rounded-2xl"
        >
          <Text className="text-white font-semibold">Try again</Text>
        </TouchableOpacity>
      </View>
    );
  }

  return (
    <View className="flex-1 bg-white">
      <View className="px-6 pt-14 pb-4 flex-row items-center gap-4">
        <TouchableOpacity onPress={() => navigation.goBack()}>
          <Text className="text-gray-400 text-base">← Back</Text>
        </TouchableOpacity>
        <Text className="text-2xl font-bold">Liked stays</Text>
      </View>

      <ScrollView
        className="flex-1"
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} />}
      >
        {stays.length === 0 ? (
          <View className="items-center justify-center px-6 pt-20">
            <Text className="text-4xl mb-4">🤍</Text>
            <Text className="text-xl font-bold mb-2">No liked stays yet</Text>
            <Text className="text-gray-500 text-center mb-6">Swipe right on stays you like and they'll appear here.</Text>
            <TouchableOpacity
              onPress={() => navigation.navigate('Swipe', { tripId })}
              className="bg-black py-4 px-8 rounded-2xl"
            >
              <Text className="text-white font-semibold">Explore stays</Text>
            </TouchableOpacity>
          </View>
        ) : (
          <View className="px-6">
            {stays.map(stay => (
              <TouchableOpacity
                key={stay.id}
                onPress={() => setDetailStay(stay)}
                className="flex-row bg-gray-50 rounded-2xl mb-4 overflow-hidden"
                activeOpacity={0.8}
              >
                {galleryUrls(stay)[0] ? (
                  <Image source={{ uri: galleryUrls(stay)[0] }} style={styles.thumbnail} resizeMode="cover" />
                ) : (
                  <View style={[styles.thumbnail, { backgroundColor: '#e5e7eb' }]} />
                )}
                <View className="flex-1 p-4 justify-between">
                  <View>
                    <Text className="font-bold text-base mb-1" numberOfLines={1}>{stay.name}</Text>
                    <Text className="text-gray-500 text-sm" numberOfLines={1}>{stay.locationName}</Text>
                    <View className="mt-1"><StayPrice stay={stay} /></View>
                  </View>
                  <View className="flex-row gap-2 mt-3">
                    {canBook(stay) && (
                      <TouchableOpacity
                        onPress={() => openStayBooking(stay, tripId)}
                        className="flex-1 py-2 rounded-xl bg-black items-center"
                      >
                        <Text className="text-white text-xs font-semibold">Book</Text>
                      </TouchableOpacity>
                    )}
                    <TouchableOpacity
                      onPress={() => handleRemove(stay.id)}
                      className="px-3 py-2 rounded-xl border border-gray-200 items-center"
                    >
                      <Text className="text-gray-400 text-xs">Remove</Text>
                    </TouchableOpacity>
                  </View>
                </View>
              </TouchableOpacity>
            ))}
            <View className="h-8" />
          </View>
        )}
      </ScrollView>

      {detailStay && <StayDetailModal stay={detailStay} tripId={tripId} onClose={() => setDetailStay(null)} showBookButton />}
    </View>
  );
}

const styles = StyleSheet.create({
  thumbnail: {
    width: 110,
    height: 130,
  },
  modalImage: {
    width: '100%',
    height: 280,
  },
});
