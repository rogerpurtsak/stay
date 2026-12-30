import React, { useRef, useState, useEffect } from 'react';
import {
  View,
  Text,
  Animated,
  PanResponder,
  Dimensions,
  TouchableOpacity,
  Image,
  StyleSheet,
} from 'react-native';
import { useRoute, RouteProp, useNavigation } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { Ionicons } from '@expo/vector-icons';
import { RootStackParamList } from '../../App';
import { apiClient } from '../api/client';
import { Stay, StayDetailModal, ImageCarousel } from '../components/StayDetailModal';
import BottomNavBar from '../components/BottomNavBar';

export { Stay };

const { width: SCREEN_WIDTH } = Dimensions.get('window');
const SWIPE_THRESHOLD = SCREEN_WIDTH * 0.3;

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
  const [currentIndex, setCurrentIndex] = useState(0);
  const [detailStay, setDetailStay] = useState<Stay | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(false);

  const currentIndexRef = useRef(0);
  const staysRef = useRef<Stay[]>([]);
  currentIndexRef.current = currentIndex;
  staysRef.current = stays;

  const position = useRef(new Animated.ValueXY()).current;

  const fetchStays = () => {
    setLoading(true);
    setError(false);
    apiClient.get<Stay[]>(`/api/trips/${tripId}/stays`)
      .then(data => {
        setStays(data);
        setCurrentIndex(0);
        data.forEach(stay => {
          stay.imageUrls.forEach(url => { if (url) Image.prefetch(url).catch(() => {}); });
        });
      })
      .catch(() => setError(true))
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    fetchStays();
  }, []);

  const animateSwipe = (liked: boolean) => {
    const toX = liked ? SCREEN_WIDTH + 100 : -(SCREEN_WIDTH + 100);
    Animated.timing(position, {
      toValue: { x: toX, y: 0 },
      duration: 250,
      useNativeDriver: false,
    }).start(async () => {
      const stay = staysRef.current[currentIndexRef.current];
      if (stay) {
        try {
          await apiClient.post(`/api/trips/${tripId}/swipes`, { stayId: stay.id, liked });
        } catch {}
      }
      position.setValue({ x: 0, y: 0 });
      setCurrentIndex(i => i + 1);
    });
  };

  const panResponder = useRef(PanResponder.create({
    onMoveShouldSetPanResponder: (_, g) => Math.abs(g.dx) > 8,
    onPanResponderMove: (_, g) => position.setValue({ x: g.dx, y: g.dy * 0.3 }),
    onPanResponderRelease: (_, g) => {
      if (g.dx > SWIPE_THRESHOLD) animateSwipe(true);
      else if (g.dx < -SWIPE_THRESHOLD) animateSwipe(false);
      else Animated.spring(position, {
        toValue: { x: 0, y: 0 },
        useNativeDriver: false,
        tension: 40,
        friction: 6,
      }).start();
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
          <Text style={{ fontSize: 20, fontWeight: '700', marginTop: 16, marginBottom: 8, textAlign: 'center' }}>Couldn't load stays</Text>
          <Text style={{ color: '#6B7280', textAlign: 'center', marginBottom: 32 }}>Check your connection and try again.</Text>
          <TouchableOpacity onPress={fetchStays} style={{ backgroundColor: '#000', paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', marginBottom: 12 }}>
            <Text style={{ color: '#fff', fontWeight: '600', fontSize: 16 }}>Try again</Text>
          </TouchableOpacity>
          <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId })} style={{ paddingVertical: 12, width: '100%', alignItems: 'center' }}>
            <Text style={{ color: '#9CA3AF', fontSize: 16 }}>Back to Trip Room</Text>
          </TouchableOpacity>
        </View>
        <BottomNavBar active="swipe" />
      </View>
    );
  }

  if (stays.length === 0) {
    return (
      <View style={{ flex: 1, backgroundColor: '#fff' }}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 24 }}>
          <Ionicons name="home-outline" size={52} color="#D1D5DB" />
          <Text style={{ fontSize: 22, fontWeight: '700', marginTop: 16, marginBottom: 8, textAlign: 'center' }}>No stays found nearby</Text>
          <Text style={{ color: '#6B7280', textAlign: 'center', marginBottom: 32 }}>Try adjusting your trip's vibe or location.</Text>
          <TouchableOpacity onPress={() => navigation.navigate('TripRoom', { tripId })} style={{ paddingVertical: 16, paddingHorizontal: 32, width: '100%', alignItems: 'center', borderWidth: 1, borderColor: '#E5E7EB', borderRadius: 16 }}>
            <Text style={{ fontWeight: '600', fontSize: 16 }}>Back to Trip Room</Text>
          </TouchableOpacity>
        </View>
        <BottomNavBar active="swipe" />
      </View>
    );
  }

  if (currentIndex >= stays.length) {
    return (
      <View style={{ flex: 1, backgroundColor: '#fff' }}>
        <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 24 }}>
          <Ionicons name="checkmark-circle-outline" size={52} color="#D1D5DB" />
          <Text style={{ fontSize: 22, fontWeight: '700', marginTop: 16, marginBottom: 8, textAlign: 'center' }}>You've seen them all</Text>
          <Text style={{ color: '#6B7280', textAlign: 'center', marginBottom: 32 }}>Your group can now see which stays everyone liked.</Text>
          <TouchableOpacity onPress={() => navigation.navigate('Matches', { tripId })} style={{ backgroundColor: '#000', paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', marginBottom: 12 }}>
            <Text style={{ color: '#fff', fontWeight: '600', fontSize: 16 }}>See Matches</Text>
          </TouchableOpacity>
          <TouchableOpacity onPress={() => navigation.navigate('Liked', { tripId })} style={{ paddingVertical: 16, paddingHorizontal: 32, borderRadius: 16, width: '100%', alignItems: 'center', borderWidth: 1, borderColor: '#E5E7EB', marginBottom: 12 }}>
            <Text style={{ fontWeight: '600', fontSize: 16 }}>My Liked Stays</Text>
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
          <ImageCarousel imageUrls={stay.imageUrls} />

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
                <Text style={{ color: 'rgba(255,255,255,0.8)' }}>{stay.locationName}</Text>
              </View>
              <View style={{ alignItems: 'flex-end' }}>
                <Text style={{ color: '#fff', fontWeight: '700', fontSize: 18 }}>€{stay.priceFrom}</Text>
                <Text style={{ color: 'rgba(255,255,255,0.7)', fontSize: 12 }}>per night</Text>
              </View>
            </View>
            {stay.rating && (
              <Text style={{ color: 'rgba(255,255,255,0.8)', fontSize: 13, marginTop: 4 }}>★ {stay.rating}</Text>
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

      <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', paddingHorizontal: 16 }}>
        <View style={styles.cardStack}>
          {renderCards()}
        </View>
      </View>

      <View style={{ flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', paddingHorizontal: 40, paddingBottom: 16, paddingTop: 8 }}>
        <TouchableOpacity
          onPress={() => animateSwipe(false)}
          style={{ width: 64, height: 64, borderRadius: 32, backgroundColor: '#fff', alignItems: 'center', justifyContent: 'center', borderWidth: 1, borderColor: '#F3F4F6' }}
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
          style={{ width: 64, height: 64, borderRadius: 32, backgroundColor: '#000', alignItems: 'center', justifyContent: 'center' }}
        >
          <Ionicons name="heart" size={28} color="#fff" />
        </TouchableOpacity>
      </View>

      <BottomNavBar active="swipe" />

      {detailStay && <StayDetailModal stay={detailStay} onClose={() => setDetailStay(null)} />}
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
