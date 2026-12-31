import { useState, useCallback, useEffect, useRef } from 'react';
import {
  View,
  Text,
  ScrollView,
  TouchableOpacity,
  Image,
  ActivityIndicator,
  Share,
  RefreshControl,
  Alert,
} from 'react-native';
import { useRoute, RouteProp, useNavigation, useFocusEffect } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { Ionicons } from '@expo/vector-icons';
import { RootStackParamList } from '../../App';
import { apiClient } from '../api/client';
import { galleryUrls } from '../stays/format';
import { Stay } from '../stays/types';
import { StayPrice } from '../components/StayPrice';
import BottomNavBar from '../components/BottomNavBar';
import { ActionSheet, ActionSheetItem } from '../components/ActionSheet';
import { TripFiltersSheet } from '../components/TripFiltersSheet';
import { TripDetail, TripFilters } from '../trips/types';
import { filtersSummary, isTripDeleted, tripActions } from '../trips/tripEdit';
import { homeState } from '../auth/authFlow';

type TripRoomRoute = RouteProp<RootStackParamList, 'TripRoom'>;

type StayCard = Stay;

type MemberLiked = {
  memberId: string;
  displayName: string;
  isGuest: boolean;
  likedStays: StayCard[];
};

function formatDate(iso: string) {
  const d = new Date(iso);
  return d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short' });
}

export default function TripRoomScreen() {
  const route = useRoute<TripRoomRoute>();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { tripId, openFilters } = route.params;

  const [trip, setTrip] = useState<TripDetail | null>(null);
  const [memberLiked, setMemberLiked] = useState<MemberLiked[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState(false);
  const [deleted, setDeleted] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [filtersOpen, setFiltersOpen] = useState(!!openFilters);
  const loadedOnce = useRef(false);

  const load = useCallback(async () => {
    const [tripData, likedData] = await Promise.all([
      apiClient.get<TripDetail>(`/api/trips/${tripId}`),
      apiClient.get<MemberLiked[]>(`/api/trips/${tripId}/member-liked`),
    ]);
    setTrip(tripData);
    setMemberLiked(likedData);
  }, [tripId]);

  // also when the room is already open underneath and is navigated to with openFilters again
  useEffect(() => {
    if (openFilters) {
      setFiltersOpen(true);
      navigation.setParams({ openFilters: undefined });
    }
  }, [openFilters]);

  const fail = (e: unknown) => {
    if (isTripDeleted(e)) setDeleted(true); else setError(true);
  };

  // reload whenever the room comes back into view (after editing the trip, swiping, …); spinner only the first time
  useFocusEffect(useCallback(() => {
    if (!loadedOnce.current) setLoading(true);
    load()
      .then(() => { setError(false); loadedOnce.current = true; })
      .catch(fail)
      .finally(() => setLoading(false));
  }, [load]));

  const handleRefresh = async () => {
    setRefreshing(true);
    await load().catch(fail);
    setRefreshing(false);
  };

  if (deleted) {
    return (
      <View className="flex-1 bg-white items-center justify-center px-6">
        <Ionicons name="trash-outline" size={52} color="#D1D5DB" />
        <Text className="text-xl font-bold mt-4 mb-2">This trip was deleted</Text>
        <Text className="text-gray-500 text-center mb-6">Its owner deleted it, so it’s no longer available.</Text>
        <TouchableOpacity onPress={() => navigation.reset(homeState())} className="bg-black px-8 py-4 rounded-2xl">
          <Text className="text-white font-semibold">Back to My Trips</Text>
        </TouchableOpacity>
      </View>
    );
  }

  if (loading && !trip) {
    return (
      <View className="flex-1 bg-white">
        <View className="flex-1 items-center justify-center">
          <ActivityIndicator size="large" />
        </View>
        <BottomNavBar active="trips" />
      </View>
    );
  }

  if (!trip) {
    return (
      <View className="flex-1 bg-white">
        <View className="flex-1 items-center justify-center px-6">
          <Ionicons name="warning-outline" size={52} color="#D1D5DB" />
          <Text className="text-xl font-bold mt-4 mb-2">Couldn't load trip</Text>
          <TouchableOpacity
            onPress={() => { setError(false); setLoading(true); load().catch(fail).finally(() => setLoading(false)); }}
            className="mt-4 bg-black px-8 py-3 rounded-2xl"
          >
            <Text className="text-white font-semibold">Try again</Text>
          </TouchableOpacity>
        </View>
        <BottomNavBar active="trips" />
      </View>
    );
  }

  const handleShare = () =>
    Share.share({
      message: `Join my trip on Stay!\n\nInvite code: ${trip.inviteCode}\n\nOpen in app: stay://join/${trip.inviteCode}`,
    });

  const confirmDelete = () =>
    Alert.alert(
      'Delete this trip?',
      'It disappears for everyone in the trip, with all votes and matches. The invite code stops working.',
      [
        { text: 'Cancel', style: 'cancel' },
        {
          text: 'Delete trip',
          style: 'destructive',
          onPress: async () => {
            try {
              await apiClient.delete(`/api/trips/${tripId}`);
              navigation.reset(homeState());
            } catch (e: any) {
              if (isTripDeleted(e)) { navigation.reset(homeState()); return; }
              Alert.alert('Couldn’t delete the trip', e?.message ?? 'Try again.');
            }
          },
        },
      ],
    );

  const confirmLeave = () =>
    Alert.alert('Leave trip?', `You'll be removed from the ${trip.locationName} trip and your votes are removed.`, [
      { text: 'Cancel', style: 'cancel' },
      {
        text: 'Leave',
        style: 'destructive',
        onPress: async () => {
          try {
            await apiClient.delete(`/api/trips/${tripId}/members/me`);
            navigation.reset(homeState());
          } catch (e: any) {
            Alert.alert('Couldn’t leave the trip', e?.message ?? 'Try again.');
          }
        },
      },
    ]);

  const saveFilters = async (f: Omit<TripFilters, 'currency'>) => {
    const updated = await apiClient.put<TripFilters>(`/api/trips/${tripId}/filters`, f);
    setTrip(t => (t ? { ...t, filters: updated } : t));
  };

  const ACTIONS: Record<string, Omit<ActionSheetItem, 'key'>> = {
    edit: { label: 'Edit trip', icon: 'create-outline', onPress: () => navigation.navigate('EditTrip', { tripId }) },
    filters: { label: 'Filters', icon: 'options-outline', onPress: () => setFiltersOpen(true) },
    share: { label: 'Share invite', icon: 'share-outline', onPress: handleShare },
    leave: { label: 'Leave trip', icon: 'exit-outline', destructive: true, onPress: confirmLeave },
    delete: { label: 'Delete trip', icon: 'trash-outline', destructive: true, onPress: confirmDelete },
  };
  const menu = tripActions(trip.viewerIsOwner).map(key => ({ key, ...ACTIONS[key] }));
  const filterChip = filtersSummary(trip.filters);

  return (
    <View className="flex-1 bg-white">
    <ScrollView
      className="flex-1"
      refreshControl={<RefreshControl refreshing={refreshing} onRefresh={handleRefresh} />}
    >
      <View className="px-6 pt-14 pb-4 flex-row items-center gap-4">
        <TouchableOpacity onPress={() => navigation.goBack()}>
          <Text className="text-gray-400 text-base">← Back</Text>
        </TouchableOpacity>
        <Text className="text-2xl font-bold">Trip Room</Text>
        <TouchableOpacity onPress={() => setMenuOpen(true)} className="ml-auto p-1" accessibilityLabel="Trip options">
          <Ionicons name="ellipsis-horizontal" size={24} color="#111827" />
        </TouchableOpacity>
      </View>

      {/* Trip info */}
      <View className="mx-6 bg-gray-50 rounded-2xl p-5 mb-6 gap-3">
        <View className="flex-row justify-between">
          <View>
            <Text className="text-xs text-gray-400 mb-1">Location</Text>
            <Text className="font-semibold">{trip.locationName}</Text>
          </View>
          <View className="items-end">
            <Text className="text-xs text-gray-400 mb-1">Guests</Text>
            <Text className="font-semibold">{trip.guests}</Text>
          </View>
        </View>
        <View>
          <Text className="text-xs text-gray-400 mb-1">Dates</Text>
          <Text className="font-semibold">{formatDate(trip.startDate)} – {formatDate(trip.endDate)}</Text>
        </View>
        {filterChip && (
          <TouchableOpacity onPress={() => setFiltersOpen(true)} className="flex-row items-center gap-1 self-start bg-white border border-gray-200 rounded-full px-3 py-1">
            <Ionicons name="options-outline" size={13} color="#374151" />
            <Text className="text-xs font-medium text-gray-700">{filterChip}</Text>
          </TouchableOpacity>
        )}
      </View>

      {/* Invite code */}
      <View className="mx-6 bg-black rounded-2xl px-5 py-4 mb-8 flex-row items-center justify-between">
        <View>
          <Text className="text-xs text-gray-400 mb-1">Invite code</Text>
          <Text className="text-white font-bold text-xl tracking-widest">{trip.inviteCode}</Text>
        </View>
        <TouchableOpacity onPress={handleShare} className="bg-white px-4 py-2 rounded-xl">
          <Text className="font-semibold text-sm">Share</Text>
        </TouchableOpacity>
      </View>

      {/* Members + liked stays */}
      <View className="px-6 mb-4">
        <Text className="text-lg font-bold mb-4">Members ({trip.members.length})</Text>

        {memberLiked.length === 0 && (
          <View className="items-center py-6">
            <Text className="text-gray-400 text-center">No members yet. Share the invite code to get started!</Text>
          </View>
        )}

        {memberLiked.map(member => (
          <View key={member.memberId} className="mb-6">
            <View className="flex-row items-center gap-2 mb-3">
              <View className="w-8 h-8 rounded-full bg-gray-200 items-center justify-center">
                <Text className="font-bold text-sm">{member.displayName[0].toUpperCase()}</Text>
              </View>
              <Text className="font-semibold text-base">{member.displayName}</Text>
              {member.isGuest && (
                <View className="bg-gray-100 px-2 py-0.5 rounded-full">
                  <Text className="text-xs text-gray-400">Guest</Text>
                </View>
              )}
              <Text className="text-gray-400 text-sm ml-auto">❤️ {member.likedStays.length}</Text>
            </View>

            {member.likedStays.length === 0 ? (
              <Text className="text-gray-400 text-sm ml-10">No liked stays yet</Text>
            ) : (
              <ScrollView horizontal showsHorizontalScrollIndicator={false} className="ml-10">
                {member.likedStays.map(stay => (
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
                    <Text className="text-gray-400 text-xs" numberOfLines={1}>{stay.locationName}</Text>
                    <View className="mt-0.5"><StayPrice stay={stay} compact /></View>
                  </View>
                ))}
              </ScrollView>
            )}
          </View>
        ))}
      </View>

      {/* Actions */}
      <View className="mx-6 mb-12 gap-3">
        <TouchableOpacity
          onPress={() => navigation.navigate('Swipe', { tripId })}
          className="py-4 rounded-2xl items-center bg-black"
        >
          <Text className="text-white font-semibold text-base">Swipe Stays</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('ActivityFeed', { tripId })}
          className="py-4 rounded-2xl items-center border border-gray-200"
        >
          <Text className="font-semibold text-base">Activity</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('Matches', { tripId })}
          className="py-4 rounded-2xl items-center border border-gray-200"
        >
          <Text className="font-semibold text-base">See Matches</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('AddedItems', { tripId })}
          className="py-4 rounded-2xl items-center border border-gray-200"
        >
          <Text className="font-semibold text-base">Added by members</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('Liked', { tripId })}
          className="py-4 rounded-2xl items-center border border-gray-200"
        >
          <Text className="font-semibold text-base">My Liked Stays</Text>
        </TouchableOpacity>
      </View>
    </ScrollView>
    <BottomNavBar active="trips" />
    <ActionSheet visible={menuOpen} title={trip.locationName} items={menu} onClose={() => setMenuOpen(false)} />
    <TripFiltersSheet tripId={tripId} guests={trip.guests} visible={filtersOpen} filters={trip.filters} onClose={() => setFiltersOpen(false)} onSave={saveFilters} />
    </View>
  );
}
