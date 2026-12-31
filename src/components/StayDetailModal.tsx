import { useEffect, useState } from 'react';
import {
  View,
  Text,
  Image,
  TouchableOpacity,
  ScrollView,
  Modal,
  StyleSheet,
  Dimensions,
} from 'react-native';
import { apiClient } from '../api/client';
import { Stay } from '../stays/types';
import { canBook, galleryUrls, isSandbox, ratingLabel, roomSummary, SANDBOX_LABEL } from '../stays/format';
import { StayPrice } from './StayPrice';
import { openStayBooking } from '../stays/bookingLink';

const { width: SCREEN_WIDTH } = Dimensions.get('window');

export type { Stay };

export function ImageCarousel({ imageUrls }: { imageUrls: string[] }) {
  const [index, setIndex] = useState(0);
  const [broken, setBroken] = useState<Record<string, true>>({});
  const urls = imageUrls.length > 0 ? imageUrls : [''];
  const current = urls[Math.min(index, urls.length - 1)];

  return (
    <View style={styles.imageContainer}>
      <View style={{ ...StyleSheet.absoluteFill }}>
        {current && !broken[current] ? (
          <Image
            source={{ uri: current }}
            style={{ ...StyleSheet.absoluteFill }}
            resizeMode="cover"
            onError={() => setBroken(b => ({ ...b, [current]: true }))}
          />
        ) : (
          <View style={{ ...StyleSheet.absoluteFill, backgroundColor: '#e5e7eb' }} />
        )}
      </View>
      <TouchableOpacity
        style={styles.imageTapLeft}
        onPress={() => setIndex(i => Math.max(0, i - 1))}
        activeOpacity={1}
      />
      <TouchableOpacity
        style={styles.imageTapRight}
        onPress={() => setIndex(i => Math.min(urls.length - 1, i + 1))}
        activeOpacity={1}
      />
      {urls.length > 1 && (
        <View style={styles.dots}>
          {urls.map((_, i) => (
            <View key={i} style={[styles.dot, i === index && styles.dotActive]} />
          ))}
        </View>
      )}
    </View>
  );
}

type StayDetailModalProps = {
  stay: Stay;
  onClose: () => void;
  showBookButton?: boolean;
  /** When set, richer details (description, photos) are loaded lazily for provider-backed stays. */
  tripId?: string;
};

export function StayDetailModal({ stay: initial, onClose, showBookButton = false, tripId }: StayDetailModalProps) {
  const [stay, setStay] = useState<Stay>(initial);

  useEffect(() => {
    setStay(initial);
    if (!tripId || initial.source === 'MOCK') return;
    let cancelled = false;
    // One lazy lookup for the property being viewed (not one per card). Failure keeps the card's own data.
    apiClient
      .get<Stay>(`/api/trips/${tripId}/stays/${initial.id}`)
      .then(detail => { if (!cancelled) setStay(detail); })
      .catch(() => {});
    return () => { cancelled = true; };
  }, [initial.id, tripId]);

  const rating = ratingLabel(stay);
  const bookable = canBook(stay);
  const room = roomSummary(stay);

  return (
    <Modal visible animationType="slide" onRequestClose={onClose}>
      <View style={{ flex: 1, backgroundColor: 'white' }}>
        <ImageCarousel imageUrls={galleryUrls(stay)} />
        <ScrollView className="px-6 pt-4">
          <View className="flex-row justify-between items-start mb-2">
            <View className="flex-1 mr-4">
              <Text className="text-2xl font-bold">{stay.name}</Text>
              {stay.starRating ? (
                <Text className="text-gray-500 text-xs mt-1">{'★'.repeat(Math.min(stay.starRating, 5))} {stay.starRating}-star property</Text>
              ) : null}
            </View>
            <StayPrice stay={stay} align="right" />
          </View>
          {stay.locationName ? <Text className="text-gray-500 mb-1">{stay.locationName}</Text> : null}
          {stay.address ? <Text className="text-gray-400 text-sm mb-1">{stay.address}</Text> : null}
          {rating ? <Text className="text-gray-700 text-sm mb-3">{rating} guest rating</Text> : <View className="mb-2" />}
          {stay.vibeTags.length > 0 && (
            <View className="flex-row flex-wrap gap-2 mb-4">
              {stay.vibeTags.map(tag => (
                <View key={tag} className="bg-gray-100 px-3 py-1 rounded-full">
                  <Text className="text-sm text-gray-600">{tag}</Text>
                </View>
              ))}
            </View>
          )}
          {room && (
            <View className="bg-gray-50 border border-gray-100 rounded-xl p-4 mb-4">
              <Text className="text-xs text-gray-400 uppercase tracking-widest mb-1">Your room for this trip</Text>
              <Text className="text-base font-semibold">{room.title}</Text>
              {room.details ? <Text className="text-gray-600 text-sm mt-0.5">{room.details}</Text> : null}
              {room.facts ? <Text className="text-gray-500 text-sm mt-0.5">{room.facts}</Text> : null}
              {stay.roomDescription ? <Text className="text-gray-600 text-sm mt-2 leading-5">{stay.roomDescription}</Text> : null}
            </View>
          )}
          {stay.description ? <Text className="text-gray-700 leading-6 mb-6">{stay.description}</Text> : null}
          {isSandbox(stay) && (
            <View className="bg-amber-50 border border-amber-200 rounded-xl p-3 mb-4">
              <Text className="text-amber-800 text-sm font-semibold mb-1">{SANDBOX_LABEL}</Text>
              <Text className="text-amber-800 text-xs">
                Prices come from a test environment and are indicative only. Nothing can be reserved here.
              </Text>
            </View>
          )}
          {showBookButton && bookable && (
            <TouchableOpacity
              onPress={() => openStayBooking(stay, tripId)}
              className="bg-black py-4 rounded-2xl items-center mb-4"
            >
              <Text className="text-white font-semibold text-base">Book Now</Text>
            </TouchableOpacity>
          )}
        </ScrollView>
        <TouchableOpacity
          onPress={onClose}
          className={`mx-6 mb-8 py-4 rounded-2xl items-center ${showBookButton && bookable ? 'border border-gray-200' : 'bg-black'}`}
        >
          <Text className={`font-semibold text-base ${showBookButton && bookable ? '' : 'text-white'}`}>Close</Text>
        </TouchableOpacity>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  imageContainer: {
    width: '100%',
    height: SCREEN_WIDTH * 0.75,
    position: 'relative',
    backgroundColor: '#e5e7eb',
  },
  imageTapLeft: {
    position: 'absolute',
    left: 0,
    top: 0,
    bottom: 0,
    width: '40%',
  },
  imageTapRight: {
    position: 'absolute',
    right: 0,
    top: 0,
    bottom: 0,
    width: '40%',
  },
  dots: {
    position: 'absolute',
    bottom: 8,
    alignSelf: 'center',
    flexDirection: 'row',
    gap: 4,
  },
  dot: {
    width: 6,
    height: 6,
    borderRadius: 3,
    backgroundColor: 'rgba(255,255,255,0.5)',
  },
  dotActive: {
    backgroundColor: 'white',
  },
});
