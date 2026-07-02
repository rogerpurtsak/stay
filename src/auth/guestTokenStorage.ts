import * as SecureStore from 'expo-secure-store';
import { randomUUID } from 'expo-crypto';
import { Platform } from 'react-native';

const GUEST_TOKEN_KEY = 'guest_token';

export const guestTokenStorage = {
  getOrCreate: async (): Promise<string> => {
    if (Platform.OS === 'web') {
      const existing = localStorage.getItem(GUEST_TOKEN_KEY);
      if (existing) return existing;
      const token = randomUUID();
      localStorage.setItem(GUEST_TOKEN_KEY, token);
      return token;
    }
    const existing = await SecureStore.getItemAsync(GUEST_TOKEN_KEY);
    if (existing) return existing;
    const token = randomUUID();
    await SecureStore.setItemAsync(GUEST_TOKEN_KEY, token);
    return token;
  },
  clear: () => Platform.OS === 'web'
    ? Promise.resolve(localStorage.removeItem(GUEST_TOKEN_KEY))
    : SecureStore.deleteItemAsync(GUEST_TOKEN_KEY),
};
