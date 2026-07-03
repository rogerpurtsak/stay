import { useEffect, useRef } from 'react';
import { Animated, Text } from 'react-native';

export function Snackbar({ message }: { message: string }) {
  const opacity = useRef(new Animated.Value(0)).current;
  const translateY = useRef(new Animated.Value(12)).current;

  useEffect(() => {
    Animated.sequence([
      Animated.parallel([
        Animated.timing(opacity, { toValue: 1, duration: 180, useNativeDriver: true }),
        Animated.timing(translateY, { toValue: 0, duration: 180, useNativeDriver: true }),
      ]),
      Animated.delay(2000),
      Animated.parallel([
        Animated.timing(opacity, { toValue: 0, duration: 250, useNativeDriver: true }),
        Animated.timing(translateY, { toValue: 8, duration: 250, useNativeDriver: true }),
      ]),
    ]).start();
  }, []);

  return (
    <Animated.View
      pointerEvents="none"
      style={{
        position: 'absolute',
        bottom: 96,
        left: 24,
        right: 24,
        backgroundColor: '#111',
        borderRadius: 14,
        paddingHorizontal: 18,
        paddingVertical: 13,
        opacity,
        transform: [{ translateY }],
        zIndex: 999,
      }}
    >
      <Text style={{ color: 'white', fontSize: 14, textAlign: 'center', fontWeight: '500' }}>
        {message}
      </Text>
    </Animated.View>
  );
}
