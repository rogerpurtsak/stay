import React, { useRef, useState, useEffect, useCallback } from 'react';
import {
  ActivityIndicator,
  View,
  Text,
  Animated,
  PanResponder,
  Dimensions,
  TouchableOpacity,
  Image,
  StyleSheet,
} from 'react-native';
import { useRoute, RouteProp, useNavigation, useFocusEffect } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { Ionicons } from '@expo/vector-icons';
import { RootStackParamList } from '../../App';
import { Stay, StayDetailModal, ImageCarousel } from '../components/StayDetailModal';
import { StayPrice } from '../components/StayPrice';
import { apiClient } from '../api/client';
import { createSwipeSubmitter } from '../stays/swipeSubmitter';
import { describeDeckError, DeckErrorView } from '../stays/deckErrors';
import { galleryUrls, hasExpiredQuotes, ratingLabel, roomSummary } from '../stays/format';
import BottomNavBar from '../components/BottomNavBar';
import { createPrefetcher, PREFETCH_AHEAD } from '../stays/prefetch';
import { exitDuration, releaseDecision, RETURN_SPRING } from '../stays/swipePhysics';
import { homeState } from '../auth/authFlow';

export { Stay };

const { width: SCREEN_WIDTH } = Dimensions.get('window');

type SwipeScreenRoute = RouteProp<RootStackParamList, 'Swipe'>;

function CardSkeleton() {
  const pulse = useRef(new Animated.Value(0.5)).current;

  useEffect(() => {
    Animated.loop(
      Animated.sequence([
        Animated.timing(pulse, { toValue: 1, duration: 700, useNativeDriver: true }),
        Animated.timing(pulse, { toValue: 0.5, duration: 700, useNativeDriver: true }),
      ])
    ).start();
  }, []);

  return (
    <Animated.View style={[styles.card, { opacity: pulse }]}>
      <View style={[styles.imageContainer, { backgroundColor: '#e5e7eb' }]} />
      <View style={{ padding: 16, gap: 8 }}>
        <View style={{ height: 18, width: '65%', backgroundColor: '#e5e7eb', borderRadius: 4 }} />
        <View style={{ height: 13, width: '45%', backgroundColor: '#e5e7eb', borderRadius: 4 }} />
      </View>
    </Animated.View>
  );
}


export default function SwipeScreen() {
  const route = useRoute<SwipeScreenRoute>();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { tripId } = route.params;

  const [stays, setStays] = useState<Stay[]>([]);
  const [totalCandidates, setTotalCandidates] = useState(0);
  const [hiddenByFilters, setHiddenByFilters] = useState(0);
  const [currentIndex, setCurrentIndex] = useState(0);
  const [detailStay, setDetailStay] = useState<Stay | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<DeckErrorView | null>(null);
  const [saving, setSaving] = useState(false);
  const [voteError, setVoteError] = useState<string | null>(null);

  const currentIndexRef = useRef(0);
  const staysRef = useRef<Stay[]>([]);
  const savingRef = useRef(false);
  currentIndexRef.current = currentIndex;
  staysRef.current = stays;

  const position = useRef(new Animated.ValueXY()).current;
  // warms the next cards' photos so they are already decoded when the top card leaves; each URL once per deck
  const prefetcher = useRef(createPrefetcher(url => Image.prefetch(url))).current;

  const applyDeck = (data: Stay[], total: number, hidden: number) => {
    setStays(data);
    setTotalCandidates(total);
    setHiddenByFilters(hidden);
    setCurrentIndex(0);
    prefetcher.reset();
    prefetcher.ahead(data, 0);
  };

  /** 'quiet' = coming back to the screen: replace the deck without the skeleton (the trip may have been edited). */
  const loadDeck = async (mode: 'load' | 'refresh' | 'quiet') => {
    if (mode === 'load') setLoading(true); else if (mode === 'refresh') setRefreshing(true);
    setError(null);
    setVoteError(null);
    try {
      const path = `/api/trips/${tripId}/stays${mode === 'refresh' ? '/refresh' : ''}`;
      const { data, headers } = mode === 'refresh'
        ? await apiClient.postWithMeta<Stay[]>(path)
        : await apiClient.getWithMeta<Stay[]>(path);
      const total = Number(headers.get('X-Deck-Total'));
      const hidden = Number(headers.get('X-Deck-Hidden-By-Filters'));
      applyDeck(data, Number.isFinite(total) ? total : data.length, Number.isFinite(hidden) ? hidden : 0);
    } catch (e) {
      setError(describeDeckError(e));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  };

  useEffect(() => {
    loadDeck('load');
  }, []);

  // back on this screen after editing the trip or its filters: show the current deck (cheap: no provider call
  // unless the trip changed). Skipped while a vote is being saved.
  const focusedOnce = useRef(false);
  useFocusEffect(useCallback(() => {
    if (!focusedOnce.current) { focusedOnce.current = true; return; }
    if (!savingRef.current) loadDeck('quiet');
  }, []));

  // Room photos/beds are loaded lazily for the card that is about to come into view (one call per swipe,
  // never one per card in the deck). Failure just leaves the card with its search-time content.
  const enrichAhead = (index: number) => {
    const target = staysRef.current[index];
    if (!target || target.source === 'MOCK' || (target.roomImageUrls?.length ?? 0) > 0) return;
    apiClient.get<Stay>(`/api/trips/${tripId}/stays/${target.id}`)
      .then(detail => {
        setStays(list => list.map(s => (s.id === detail.id ? { ...s, ...detail } : s)));
        prefetcher.stays([detail]);
      })
      .catch(() => {});
  };

  // The vote is saved first; the card only advances once the server confirmed it.
  const submitter = useRef(createSwipeSubmitter({
    post: (stayId, liked) => apiClient.post(`/api/trips/${tripId}/swipes`, { stayId, liked }),
    onConfirmed: () => {},
    onFailed: () => {},
  })).current;

  // cancelled swipe: carry the release velocity into an underdamped spring for a slight overshoot
  const springBack = (vx = 0, vy = 0) =>
    Animated.spring(position, {
      toValue: { x: 0, y: 0 },
      velocity: { x: vx, y: vy * 0.3 },
      useNativeDriver: false,
      ...RETURN_SPRING,
    }).start();

  const animateSwipe = (liked: boolean, vx = 0) => {
    if (savingRef.current) return;                 // block overlapping gestures/buttons while a vote is saving
    const stay = staysRef.current[currentIndexRef.current];
    if (!stay) return;

    savingRef.current = true;
    setSaving(true);
    setVoteError(null);

    const toX = liked ? SCREEN_WIDTH + 100 : -(SCREEN_WIDTH + 100);
    Animated.timing(position, { toValue: { x: toX, y: 0 }, duration: exitDuration(vx), useNativeDriver: false }).start(async () => {
      const ok = await submitter.submit(stay.id, liked);
      if (ok) {
        position.setValue({ x: 0, y: 0 });
        const next = currentIndexRef.current + 1;
        prefetcher.ahead(staysRef.current, next);
        enrichAhead(next + PREFETCH_AHEAD - 1);
        setCurrentIndex(next);
      } else {
        // not saved: bring the card back and let the user try again; nothing advanced
        springBack();
        setVoteError('Couldn’t save your vote. Check your connection and try again.');
      }
      savingRef.current = false;
      setSaving(false);
    });
  };

  const panResponder = useRef(PanResponder.create({
    onMoveShouldSetPanResponder: (_, g) => !savingRef.current && Math.abs(g.dx) > 8,
    onPanResponderMove: (_, g) => position.setValue({ x: g.dx, y: g.dy * 0.3 }),
    onPanResponderRelease: (_, g) => {
      if (savingRef.current) { springBack(g.vx, g.vy); return; }
      const decision = releaseDecision(g.dx, g.vx, SCREEN_WIDTH);
      if (decision === 'like') animateSwipe(true, g.vx);
      else if (decision === 'pass') animateSwipe(false, g.vx);
      else springBack(g.vx, g.vy);
    },
    onPanResponderTerminate: (_, g) => {
      if (!savingRef.current) springBack(g.vx, g.vy);
    },
  })).current;

  const rotate = position.x.interpolate({
    inputRange: [-SCREEN_WIDTH / 2, 0, SCREEN_WIDTH / 2],
    outputRange: ['-8deg', '0deg', '8deg'],
    extrapolate: 'clamp',
  });

  const likeOpacity = position.x.interpolate({
    inputRange: [0, SCREEN_WIDTH / 4],
    outputRange: [0, 1],
    extrapolate: 'clamp',
  });

  const passOpacity = position.x.interpolate({
    inputRange: [-SCREEN_WIDTH / 4, 0],
    outputRange: [1, 0],
    extrapolate: 'clamp',
  });

  if (loading) {
    return (
      <View style={{ flex: 1, backgroundColor: '#F9FAFB' }}>
        <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', paddingHorizontal: 24, paddingTop: 56, paddingBottom: 8 }}>
          <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId })}>
            <Text style={{ color: '#9CA3AF' }}>← Room</Text>
          </TouchableOpacity>
        </View>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 16 }}>
          <View style={styles.cardStack}>
            <CardSkeleton />
          </View>
        </View>
        <View style={{ height: 80 }} />
        <BottomNavBar active="swipe" />
      </View>
    );
  }

  if (error) {
    return (
      <View style={{ flex: 1, backgroundColor: '#fff' }}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 24 }}>
          <Ionicons name="warning-outline" size={52} color="#D1D5DB" />
          <Text style={{ fontSize: 20, fontWeight: '700', marginTop: 16, marginBottom: 8, textAlign: 'center' }}>{error.title}</Text>
          <Text style={{ color: '#6B7280', textAlign: 'center', marginBottom: 32 }}>{error.message}</Text>
          {error.tripGone && (
            <TouchableOpacity onPress={() => navigation.reset(homeState())} style={{ backgroundColor: '#000', paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', marginBottom: 12 }}>
              <Text style={{ color: '#fff', fontWeight: '600', fontSize: 16 }}>Back to My Trips</Text>
            </TouchableOpacity>
          )}
          {error.retryable && (
            <TouchableOpacity onPress={() => loadDeck('load')} style={{ backgroundColor: '#000', paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', marginBottom: 12 }}>
              <Text style={{ color: '#fff', fontWeight: '600', fontSize: 16 }}>Try again</Text>
            </TouchableOpacity>
          )}
          {!error.tripGone && (
            <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId })} style={{ paddingVertical: 12, width: '100%', alignItems: 'center' }}>
              <Text style={{ color: '#9CA3AF', fontSize: 16 }}>Back to Trip Room</Text>
            </TouchableOpacity>
          )}
        </View>
        <BottomNavBar active="swipe" />
      </View>
    );
  }

  // the filters hide every card that is left: say so, instead of "nothing found" / "all voted"
  if (currentIndex >= stays.length && hiddenByFilters > 0) {
    return (
      <View style={{ flex: 1, backgroundColor: '#fff' }}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 24 }}>
          <Ionicons name="options-outline" size={52} color="#D1D5DB" />
          <Text style={{ fontSize: 22, fontWeight: '700', marginTop: 16, marginBottom: 8, textAlign: 'center' }}>
            {stays.length === 0 ? 'No stays match your filters' : 'No more stays match your filters'}
          </Text>
          <Text style={{ color: '#6B7280', textAlign: 'center', marginBottom: 32 }}>
            {hiddenByFilters} {hiddenByFilters === 1 ? 'stay is' : 'stays are'} hidden by the trip’s budget or star filter.
          </Text>
          <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId, openFilters: true })} style={{ backgroundColor: '#000', paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', marginBottom: 12 }}>
            <Text style={{ color: '#fff', fontWeight: '600', fontSize: 16 }}>Change filters</Text>
          </TouchableOpacity>
          <TouchableOpacity onPress={() => navigation.navigate('Matches', { tripId })} style={{ paddingVertical: 16, paddingHorizontal: 32, width: '100%', alignItems: 'center', borderWidth: 1, borderColor: '#E5E7EB', borderRadius: 16 }}>
            <Text style={{ fontWeight: '600', fontSize: 16 }}>See Matches</Text>
          </TouchableOpacity>
        </View>
        <BottomNavBar active="swipe" />
      </View>
    );
  }

  if (stays.length === 0 && totalCandidates === 0) {
    return (
      <View style={{ flex: 1, backgroundColor: '#fff' }}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 24 }}>
          <Ionicons name="home-outline" size={52} color="#D1D5DB" />
          <Text style={{ fontSize: 22, fontWeight: '700', marginTop: 16, marginBottom: 8, textAlign: 'center' }}>No stays found nearby</Text>
          <Text style={{ color: '#6B7280', textAlign: 'center', marginBottom: 32 }}>
            Nothing is available for your dates, party size and area right now. Search again later, or create a trip with different dates or a wider radius.
          </Text>
          <TouchableOpacity onPress={() => loadDeck('refresh')} disabled={refreshing} style={{ backgroundColor: '#000', paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', marginBottom: 12, opacity: refreshing ? 0.6 : 1 }}>
            {refreshing ? <ActivityIndicator color="#fff" /> : <Text style={{ color: '#fff', fontWeight: '600', fontSize: 16 }}>Search again</Text>}
          </TouchableOpacity>
          <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId })} style={{ paddingVertical: 16, paddingHorizontal: 32, width: '100%', alignItems: 'center', borderWidth: 1, borderColor: '#E5E7EB', borderRadius: 16 }}>
            <Text style={{ fontWeight: '600', fontSize: 16 }}>Back to Trip Room</Text>
          </TouchableOpacity>
        </View>
        <BottomNavBar active="swipe" />
      </View>
    );
  }

  if (currentIndex >= stays.length) {   // every card in the shared deck has been voted on
    return (
      <View style={{ flex: 1, backgroundColor: '#fff' }}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 24 }}>
          <Ionicons name="checkmark-circle-outline" size={52} color="#D1D5DB" />
          <Text style={{ fontSize: 22, fontWeight: '700', marginTop: 16, marginBottom: 8, textAlign: 'center' }}>No more stays nearby</Text>
          <Text style={{ color: '#6B7280', textAlign: 'center', marginBottom: 32 }}>
            You’ve voted on all {totalCandidates} {totalCandidates === 1 ? 'stay' : 'stays'} in this trip. See what your group agrees on, or look for more.
          </Text>
          <TouchableOpacity onPress={() => navigation.navigate('Matches', { tripId })} style={{ backgroundColor: '#000', paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', marginBottom: 12 }}>
            <Text style={{ color: '#fff', fontWeight: '600', fontSize: 16 }}>See Matches</Text>
          </TouchableOpacity>
          <TouchableOpacity onPress={() => navigation.navigate('Liked', { tripId })} style={{ paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', borderWidth: 1, borderColor: '#E5E7EB', marginBottom: 12 }}>
            <Text style={{ fontWeight: '600', fontSize: 16 }}>My Liked Stays</Text>
          </TouchableOpacity>
          <TouchableOpacity onPress={() => loadDeck('refresh')} disabled={refreshing} style={{ paddingVertical: 12, width: '100%', alignItems: 'center' }}>
            {refreshing ? <ActivityIndicator /> : <Text style={{ color: '#374151', fontSize: 16 }}>Look for more stays</Text>}
          </TouchableOpacity>
          <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId })} style={{ paddingVertical: 12, width: '100%', alignItems: 'center' }}>
            <Text style={{ color: '#9CA3AF', fontSize: 16 }}>Trip Room</Text>
          </TouchableOpacity>
        </View>
        <BottomNavBar active="swipe" />
      </View>
    );
  }

  const renderCards = () => {
    const visible = stays.slice(currentIndex, currentIndex + 3);
    return [...visible].reverse().map((stay, reversedIdx) => {
      const offset = visible.length - 1 - reversedIdx;
      const isTop = offset === 0;

      const cardStyle = isTop
        ? {
            transform: [
              { translateX: position.x },
              { translateY: position.y },
              { rotate },
            ],
          }
        : {
            transform: [
              { scale: 1 - offset * 0.04 },
              { translateY: -offset * 12 },
            ],
          };

      return (
        <Animated.View
          key={stay.id}
          style={[styles.card, cardStyle]}
          {...(isTop ? panResponder.panHandlers : {})}
        >
          <ImageCarousel imageUrls={galleryUrls(stay)} />

          {isTop && (
            <>
              <Animated.View style={[styles.label, styles.likeLabel, { opacity: likeOpacity }]}>
                <Text style={styles.labelText}>LIKE</Text>
              </Animated.View>
              <Animated.View style={[styles.label, styles.passLabel, { opacity: passOpacity }]}>
                <Text style={styles.labelText}>PASS</Text>
              </Animated.View>
            </>
          )}

          <View style={styles.cardInfo}>
            <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'flex-end' }}>
              <View style={{ flex: 1, marginRight: 16 }}>
                <Text style={{ fontSize: 20, fontWeight: '700', color: '#fff' }}>{stay.name}</Text>
                {stay.locationName ? <Text style={{ color: 'rgba(255,255,255,0.8)' }}>{stay.locationName}</Text> : null}
              </View>
              <StayPrice stay={stay} light align="right" />
            </View>
            {roomSummary(stay) && (
              <View style={{ marginTop: 6 }}>
                <Text numberOfLines={1} style={{ color: '#fff', fontSize: 13, fontWeight: '600' }}>{roomSummary(stay)!.title}</Text>
                <Text numberOfLines={1} style={{ color: 'rgba(255,255,255,0.75)', fontSize: 12 }}>
                  {[roomSummary(stay)!.details, roomSummary(stay)!.facts].filter(Boolean).join(' · ')}
                </Text>
              </View>
            )}
            {ratingLabel(stay) && (
              <Text style={{ color: 'rgba(255,255,255,0.8)', fontSize: 13, marginTop: 4 }}>{ratingLabel(stay)}</Text>
            )}
          </View>
        </Animated.View>
      );
    });
  };

  return (
    <View style={{ flex: 1, backgroundColor: '#F9FAFB' }}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', paddingHorizontal: 24, paddingTop: 56, paddingBottom: 8 }}>
        <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId })}>
          <Text style={{ color: '#9CA3AF' }}>← Room</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('Liked', { tripId })}
          style={{ flexDirection: 'row', alignItems: 'center', gap: 4 }}
        >
          <Ionicons name="heart-outline" size={16} color="#374151" />
          <Text style={{ fontSize: 14, fontWeight: '500', color: '#374151' }}>Liked</Text>
        </TouchableOpacity>
      </View>

      {hasExpiredQuotes(stays.slice(currentIndex, currentIndex + 3)) && (
        <TouchableOpacity
          onPress={() => loadDeck('refresh')}
          disabled={refreshing}
          style={{ marginHorizontal: 24, marginBottom: 4, backgroundColor: '#FEF3C7', borderRadius: 12, paddingVertical: 10, paddingHorizontal: 14, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' }}
        >
          <Text style={{ color: '#92400E', fontSize: 13, flex: 1 }}>Prices are out of date.</Text>
          {refreshing ? <ActivityIndicator size="small" /> : <Text style={{ color: '#92400E', fontWeight: '700', fontSize: 13 }}>Refresh prices</Text>}
        </TouchableOpacity>
      )}
      {voteError && (
        <View style={{ marginHorizontal: 24, marginBottom: 4, backgroundColor: '#FEE2E2', borderRadius: 12, paddingVertical: 10, paddingHorizontal: 14 }}>
          <Text style={{ color: '#991B1B', fontSize: 13 }}>{voteError}</Text>
        </View>
      )}

      <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 16 }}>
        <View style={styles.cardStack}>
          {renderCards()}
        </View>
      </View>

      <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', paddingHorizontal: 40, paddingBottom: 16, paddingTop: 8 }}>
        <TouchableOpacity
          onPress={() => animateSwipe(false)}
          disabled={saving}
          style={{ width: 64, height: 64, borderRadius: 32, backgroundColor: '#fff', alignItems: 'center', justifyContent: 'center', borderWidth: 1, borderColor: '#F3F4F6', opacity: saving ? 0.5 : 1 }}
        >
          <Ionicons name="close" size={28} color="#374151" />
        </TouchableOpacity>

        <TouchableOpacity
          onPress={() => setDetailStay(stays[currentIndex])}
          style={{ width: 48, height: 48, borderRadius: 24, backgroundColor: '#fff', alignItems: 'center', justifyContent: 'center', borderWidth: 1, borderColor: '#F3F4F6' }}
        >
          <Ionicons name="information-circle-outline" size={22} color="#374151" />
        </TouchableOpacity>

        <TouchableOpacity
          onPress={() => animateSwipe(true)}
          disabled={saving}
          style={{ width: 64, height: 64, borderRadius: 32, backgroundColor: '#000', alignItems: 'center', justifyContent: 'center', opacity: saving ? 0.5 : 1 }}
        >
          <Ionicons name="heart" size={28} color="#fff" />
        </TouchableOpacity>
      </View>

      <BottomNavBar active="swipe" />

      {detailStay && <StayDetailModal stay={detailStay} tripId={tripId} onClose={() => setDetailStay(null)} />}
    </View>
  );
}

const styles = StyleSheet.create({
  cardStack: {
    width: SCREEN_WIDTH - 32,
    height: SCREEN_WIDTH * 1.25,
  },
  card: {
    position: 'absolute',
    width: '100%',
    height: '100%',
    borderRadius: 20,
    overflow: 'hidden',
    backgroundColor: '#f3f4f6',
    shadowColor: '#000',
    shadowOffset: { width: 0, height: 4 },
    shadowOpacity: 0.1,
    shadowRadius: 12,
    elevation: 5,
  },
  imageContainer: {
    width: '100%',
    height: '75%',
    position: 'relative',
  },
  cardInfo: {
    position: 'absolute',
    bottom: 0,
    left: 0,
    right: 0,
    padding: 16,
    paddingBottom: 20,
    backgroundColor: 'rgba(0,0,0,0.45)',
  },
  label: {
    position: 'absolute',
    top: 40,
    paddingHorizontal: 12,
    paddingVertical: 6,
    borderRadius: 8,
    borderWidth: 3,
    zIndex: 10,
  },
  likeLabel: {
    left: 20,
    borderColor: '#22c55e',
    backgroundColor: 'rgba(34,197,94,0.15)',
    transform: [{ rotate: '-15deg' }],
  },
  passLabel: {
    right: 20,
    borderColor: '#ef4444',
    backgroundColor: 'rgba(239,68,68,0.15)',
    transform: [{ rotate: '15deg' }],
  },
  labelText: {
    fontSize: 18,
    fontWeight: '800',
    color: 'white',
    letterSpacing: 1,
  },
});
