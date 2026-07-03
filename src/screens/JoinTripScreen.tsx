import { useState } from 'react';
import { View, Text, TextInput, TouchableOpacity, ActivityIndicator } from 'react-native';
import { useNavigation, useRoute, RouteProp } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../App';
import { apiClient } from '../api/client';
import { useAuth } from '../auth/AuthContext';

type JoinResponse = { tripId: string; inviteCode: string; locationName: string };

export default function JoinTripScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const route = useRoute<RouteProp<RootStackParamList, 'JoinTrip'>>();
  const { user } = useAuth();
  const [code, setCode] = useState(route.params?.inviteCode ?? '');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleJoin = async () => {
    const trimmed = code.trim().toLowerCase();
    if (!trimmed) {
      setError('Please enter an invite code');
      return;
    }

    if (!user) {
      navigation.navigate('Auth', { joinInviteCode: trimmed });
      return;
    }

    setLoading(true);
    setError('');
    try {
      const resp = await apiClient.post<JoinResponse>(`/api/trips/${trimmed}/join`, {});
      navigation.replace('TripRoom', { tripId: resp.tripId });
    } catch (e: any) {
      setError(e?.message ?? 'Could not find trip. Check the code and try again.');
    } finally {
      setLoading(false);
    }
  };

  return (
    <View className="flex-1 bg-white px-6 pt-14">
      <TouchableOpacity onPress={() => navigation.goBack()} className="mb-8">
        <Text className="text-gray-400 text-base">← Back</Text>
      </TouchableOpacity>

      <Text className="text-3xl font-bold mb-2">Join a trip</Text>
      <Text className="text-gray-500 mb-8">Ask a friend for their invite code</Text>

      <TextInput
        className="border border-gray-200 rounded-xl px-4 py-4 mb-3 text-xl text-center"
        placeholder="Enter code"
        value={code}
        onChangeText={t => { setCode(t); setError(''); }}
        autoCapitalize="none"
        autoCorrect={false}
        maxLength={8}
      />

      {error ? <Text className="text-red-500 text-sm mb-3 text-center">{error}</Text> : null}

      <TouchableOpacity
        onPress={handleJoin}
        disabled={loading}
        className="bg-black py-4 rounded-2xl items-center mt-2"
      >
        {loading
          ? <ActivityIndicator color="white" />
          : <Text className="text-white font-semibold text-base">Join trip</Text>}
      </TouchableOpacity>
    </View>
  );
}
