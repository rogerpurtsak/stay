import * as SecureStore from 'expo-secure-store';
import { Platform } from 'react-native';

const TOKEN_KEY = 'auth_token';

const webStorage = {
  save: (key: string, value: string) => { localStorage.setItem(key, value); return Promise.resolve(); },
  load: (key: string) => Promise.resolve(localStorage.getItem(key)),
  clear: (key: string) => { localStorage.removeItem(key); return Promise.resolve(); },
};

export const tokenStorage = Platform.OS === 'web'
  ? {
      save: (token: string) => webStorage.save(TOKEN_KEY, token),
      load: () => webStorage.load(TOKEN_KEY),
      clear: () => webStorage.clear(TOKEN_KEY),
    }
  : {
      save: (token: string) => SecureStore.setItemAsync(TOKEN_KEY, token),
      load: () => SecureStore.getItemAsync(TOKEN_KEY),
      clear: () => SecureStore.deleteItemAsync(TOKEN_KEY),
    };
