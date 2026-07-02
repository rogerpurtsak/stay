import { useState } from 'react';
import { View, Text, TouchableOpacity, ActivityIndicator } from 'react-native';
import { useNavigation } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { RootStackParamList } from '../../../App';
import StepDates from './StepDates';
import StepGuests from './StepGuests';
import StepLocation from './StepLocation';
import StepRadius from './StepRadius';
import StepVibe from './StepVibe';
import { apiClient } from '../../api/client';
import { useAuth } from '../../auth/AuthContext';

export type OnboardingData = {
  startDate: string;
  endDate: string;
  guests: number;
  location: string;
  radiusKm: number;
  vibe: string;
};

const TOTAL_STEPS = 5;

export default function OnboardingScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { user } = useAuth();
  const [step, setStep] = useState(0);
  const [data, setData] = useState<Partial<OnboardingData>>({});
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');

  const next = async (update: Partial<OnboardingData>) => {
    const updated = { ...data, ...update };
    setData(updated);
    if (step < TOTAL_STEPS - 1) {
      setStep(step + 1);
      return;
    }

    const onboardingData = updated as OnboardingData;

    if (user) {
      setSubmitting(true);
      setError('');
      try {
        const trip = await apiClient.post<{ tripId: string; inviteCode: string }>('/api/trips', {
          locationName: onboardingData.location,
          radiusKm: onboardingData.radiusKm,
          guests: onboardingData.guests,
          vibe: onboardingData.vibe,
          startDate: onboardingData.startDate,
          endDate: onboardingData.endDate,
        });
        navigation.navigate('TripLanding', {
          tripId: trip.tripId,
          inviteCode: trip.inviteCode,
          locationName: onboardingData.location,
          startDate: onboardingData.startDate,
          endDate: onboardingData.endDate,
          guests: onboardingData.guests,
        });
      } catch (e: any) {
        setError(e?.message ?? 'Something went wrong. Try again.');
      } finally {
        setSubmitting(false);
      }
    } else {
      navigation.navigate('Auth', { onboardingData });
    }
  };

  const back = () => {
    if (step > 0) setStep(step - 1);
  };

  const progress = (step + 1) / TOTAL_STEPS;

  const steps = [
    <StepDates key="dates" onNext={next} />,
    <StepGuests key="guests" onNext={next} />,
    <StepLocation key="location" onNext={next} />,
    <StepRadius key="radius" onNext={next} />,
    <StepVibe key="vibe" onNext={next} />,
  ];

  return (
    <View className="flex-1 bg-white">
      <View className="px-6 pt-14 pb-2">
        <View className="h-1 bg-gray-200 rounded-full">
          <View
            className="h-1 bg-black rounded-full"
            style={{ width: `${progress * 100}%` }}
          />
        </View>
        <Text className="text-xs text-gray-400 mt-2 text-right">
          {step + 1} / {TOTAL_STEPS}
        </Text>
      </View>

      <View className="flex-1 px-6 pt-6">
        {steps[step]}
      </View>

      {error ? (
        <Text className="text-red-500 text-sm text-center mx-6 mb-2">{error}</Text>
      ) : null}

      {submitting ? (
        <View className="px-6 pb-6 items-center">
          <ActivityIndicator size="small" />
        </View>
      ) : step > 0 ? (
        <TouchableOpacity onPress={back} className="px-6 pb-6">
          <Text className="text-gray-400 text-sm">← Back</Text>
        </TouchableOpacity>
      ) : null}

      {!user && !submitting && (
        <TouchableOpacity
          onPress={() => navigation.navigate('Auth', {})}
          className="px-6 pb-8 items-center"
        >
          <Text className="text-gray-400 text-sm">
            Already have an account? <Text className="text-black font-semibold">Log in</Text>
          </Text>
        </TouchableOpacity>
      )}
    </View>
  );
}
