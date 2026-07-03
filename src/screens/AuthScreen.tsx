import { useRoute, RouteProp, useNavigation } from '@react-navigation/native';
import { RootStackParamList } from '../../App';
import { useState } from 'react';
import { View, Text, TouchableOpacity, TextInput } from 'react-native';
import { OnboardingData } from './onboarding/OnboardingScreen';
import { apiClient } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';

type AuthScreenRoute = RouteProp<RootStackParamList, 'Auth'>;
type AuthResponse = {
  token: string;
  userId: string;
  displayName: string;
};
type JoinResponse = { tripId: string; inviteCode: string; locationName: string };

async function afterAuth(
  navigation: NativeStackNavigationProp<RootStackParamList>,
  onboardingData: OnboardingData | undefined,
  joinInviteCode: string | undefined
) {
  if (joinInviteCode) {
    const trip = await apiClient.post<JoinResponse>(`/api/trips/${joinInviteCode}/join`, {});
    navigation.replace('TripRoom', { tripId: trip.tripId });
  } else if (onboardingData) {
    const trip = await apiClient.post<{ tripId: string; inviteCode: string }>('/api/trips', {
      locationName: onboardingData.location,
      radiusKm: onboardingData.radiusKm,
      guests: onboardingData.guests,
      vibe: onboardingData.vibe,
      startDate: onboardingData.startDate,
      endDate: onboardingData.endDate,
    });
    navigation.replace('TripLanding', {
      tripId: trip.tripId,
      inviteCode: trip.inviteCode,
      locationName: onboardingData.location,
      startDate: onboardingData.startDate,
      endDate: onboardingData.endDate,
      guests: onboardingData.guests,
    });
  } else {
    navigation.replace('MainTabs');
  }
}

function LoginForm({
  onboardingData,
  joinInviteCode,
}: {
  onboardingData?: OnboardingData;
  joinInviteCode?: string;
}) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const { login } = useAuth();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();

  const handleSubmit = async () => {
    setError('');
    try {
      const response = await apiClient.post<AuthResponse>('/api/auth/login', { email, password });
      await login(response.token, response.userId, response.displayName);
      await afterAuth(navigation, onboardingData, joinInviteCode);
    } catch (e: any) {
      setError(e?.message ?? 'Something went wrong. Try again.');
    }
  };

  return (
    <View>
      <TextInput
        className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
        placeholder="Email"
        value={email}
        onChangeText={t => { setEmail(t); setError(''); }}
        autoCapitalize="none"
        keyboardType="email-address"
      />
      <TextInput
        className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
        placeholder="Password"
        value={password}
        onChangeText={t => { setPassword(t); setError(''); }}
        secureTextEntry
      />
      {error ? <Text className="text-red-500 text-sm mb-3 -mt-1">{error}</Text> : null}
      <TouchableOpacity
        onPress={handleSubmit}
        className="bg-black py-4 rounded-2xl items-center"
      >
        <Text className="text-white font-semibold text-base">Log in</Text>
      </TouchableOpacity>
    </View>
  );
}

function RegisterForm({
  onboardingData,
  joinInviteCode,
}: {
  onboardingData?: OnboardingData;
  joinInviteCode?: string;
}) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const [error, setError] = useState('');
  const { login } = useAuth();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();

  const handleSubmit = async () => {
    setError('');
    try {
      const response = await apiClient.post<AuthResponse>('/api/auth/register', { displayName, email, password });
      await login(response.token, response.userId, response.displayName);
      await afterAuth(navigation, onboardingData, joinInviteCode);
    } catch (e: any) {
      setError(e?.message ?? 'Something went wrong. Try again.');
    }
  };

  return (
    <View>
      <TextInput
        className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
        placeholder="Name"
        value={displayName}
        onChangeText={t => { setDisplayName(t); setError(''); }}
        autoCapitalize="words"
      />
      <TextInput
        className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
        placeholder="Email"
        value={email}
        onChangeText={t => { setEmail(t); setError(''); }}
        autoCapitalize="none"
        keyboardType="email-address"
      />
      <TextInput
        className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
        placeholder="Password"
        value={password}
        onChangeText={t => { setPassword(t); setError(''); }}
        secureTextEntry
      />
      {error ? <Text className="text-red-500 text-sm mb-3 -mt-1">{error}</Text> : null}
      <TouchableOpacity
        onPress={handleSubmit}
        className="bg-black py-4 rounded-2xl items-center"
      >
        <Text className="text-white font-semibold text-base">Create account</Text>
      </TouchableOpacity>
    </View>
  );
}

export default function AuthScreen() {
  const route = useRoute<AuthScreenRoute>();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { onboardingData, joinInviteCode } = route.params;
  const [isLogin, setIsLogin] = useState(true);

  return (
    <View className="flex-1 bg-white px-6 pt-14">
      <TouchableOpacity onPress={() => navigation.goBack()} className="mb-6">
        <Text className="text-gray-400 text-base">← Back</Text>
      </TouchableOpacity>

      <View className="flex-row gap-6 mb-8">
        <TouchableOpacity onPress={() => setIsLogin(true)}>
          <Text className={isLogin ? 'text-xl font-bold' : 'text-xl text-gray-400'}>Log in</Text>
        </TouchableOpacity>
        <TouchableOpacity onPress={() => setIsLogin(false)}>
          <Text className={!isLogin ? 'text-xl font-bold' : 'text-xl text-gray-400'}>Register</Text>
        </TouchableOpacity>
      </View>

      {isLogin
        ? <LoginForm onboardingData={onboardingData} joinInviteCode={joinInviteCode} />
        : <RegisterForm onboardingData={onboardingData} joinInviteCode={joinInviteCode} />}
    </View>
  );
}
