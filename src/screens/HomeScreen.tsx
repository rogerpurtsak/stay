import { useEffect } from 'react';
import { Text, View, TouchableOpacity, ActivityIndicator } from 'react-native';
import { useNavigation } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../App';
import { useAuth } from '../auth/AuthContext';

export default function HomeScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { user, loading: authLoading } = useAuth();

  useEffect(() => {
    if (!authLoading && user) {
      navigation.replace('MainTabs');
    }
  }, [user, authLoading]);

  if (authLoading || user) {
    return (
      <View className="flex-1 bg-white items-center justify-center">
        <ActivityIndicator size="large" />
      </View>
    );
  }

  return (
    <View className="flex-1 bg-white px-6">
      <View className="flex-1 items-center justify-center">
        <Text className="text-4xl font-bold mb-2">Stay</Text>
        <Text className="text-base text-gray-500 mb-10">Discover your next stay</Text>
        <TouchableOpacity
          onPress={() => navigation.navigate('Onboarding')}
          className="bg-black py-4 rounded-2xl mb-4 w-full items-center"
        >
          <Text className="text-white font-semibold text-base">Create a trip</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('JoinTrip')}
          className="py-4 rounded-2xl border border-gray-200 mb-4 w-full items-center"
        >
          <Text className="font-semibold text-base">Join a trip</Text>
        </TouchableOpacity>
        <TouchableOpacity
          onPress={() => navigation.navigate('Auth', {})}
          className="py-3 w-full items-center"
        >
          <Text className="text-gray-500 text-base">Log in</Text>
        </TouchableOpacity>
      </View>
    </View>
  );
}
