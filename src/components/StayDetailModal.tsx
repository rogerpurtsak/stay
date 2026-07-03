import { useState } from 'react';
import {
  View,
  Text,
  Image,
  TouchableOpacity,
  ScrollView,
  Modal,
  StyleSheet,
  Linking,
  Dimensions,
} from 'react-native';

const { width: SCREEN_WIDTH } = Dimensions.get('window');

export type Stay = {
  id: string;
  name: string;
  locationName: string;
  priceFrom: number;
  rating: number;
  description: string;
  bookingUrl: string;
  vibeTags: string[];
  imageUrls: string[];
};

export function ImageCarousel({ imageUrls }: { imageUrls: string[] }) {
  const [index, setIndex] = useState(0);
  const urls = imageUrls.length > 0 ? imageUrls : [''];

  return (
    <View style={styles.imageContainer}>
      <View style={{ ...StyleSheet.absoluteFillObject }}>
        {urls[index] ? (
          <Image source={{ uri: urls[index] }} style={{ ...StyleSheet.absoluteFillObject }} resizeMode="cover" />
        ) : (
          <View style={{ ...StyleSheet.absoluteFillObject, backgroundColor: '#e5e7eb' }} />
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
};

export function StayDetailModal({ stay, onClose, showBookButton = false }: StayDetailModalProps) {
  return (
    <Modal visible animationType="slide" onRequestClose={onClose}>
      <View style={{ flex: 1, backgroundColor: 'white' }}>
        <ImageCarousel imageUrls={stay.imageUrls} />
        <ScrollView className="px-6 pt-4">
          <View className="flex-row justify-between items-start mb-2">
            <Text className="text-2xl font-bold flex-1 mr-4">{stay.name}</Text>
            <Text className="text-lg font-semibold">
              €{stay.priceFrom}<Text className="text-gray-400 text-sm">/night</Text>
            </Text>
          </View>
          <Text className="text-gray-500 mb-3">{stay.locationName}</Text>
          {stay.vibeTags.length > 0 && (
            <View className="flex-row flex-wrap gap-2 mb-4">
              {stay.vibeTags.map(tag => (
                <View key={tag} className="bg-gray-100 px-3 py-1 rounded-full">
                  <Text className="text-sm text-gray-600">{tag}</Text>
                </View>
              ))}
            </View>
          )}
          <Text className="text-gray-700 leading-6 mb-6">{stay.description}</Text>
          {showBookButton && (
            <TouchableOpacity
              onPress={() => Linking.openURL(stay.bookingUrl)}
              className="bg-black py-4 rounded-2xl items-center mb-4"
            >
              <Text className="text-white font-semibold text-base">Book Now</Text>
            </TouchableOpacity>
          )}
        </ScrollView>
        <TouchableOpacity
          onPress={onClose}
          className={`mx-6 mb-8 py-4 rounded-2xl items-center ${showBookButton ? 'border border-gray-200' : 'bg-black'}`}
        >
          <Text className={`font-semibold text-base ${showBookButton ? '' : 'text-white'}`}>Close</Text>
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
