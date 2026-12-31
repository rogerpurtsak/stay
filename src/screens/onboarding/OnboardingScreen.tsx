import { useRef, useState } from 'react';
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
import { OnboardingData, tripRequestBody } from '../../stays/tripRequest';
import { createTrip } from '../../auth/authFlow';

export type { OnboardingData };
export { tripRequestBody };

const TOTAL_STEPS = 5;

export default function OnboardingScreen() {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { user } = useAuth();
  const [step, setStep] = useState(0);
  const [data, setData] = useState<Partial<OnboardingData>>({});
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const creating = useRef(false);   // a double tap on the last step must not create two trips

  const next = async (update: Partial<OnboardingData>) => {
    const updated = { ...data, ...update };
    setData(updated);
    if (step < TOTAL_STEPS - 1) {
      setStep(step + 1);
      return;
    }

    const onboardingData = updated as OnboardingData;

    if (user) {
      if (creating.current) return;
      creating.current = true;
      setSubmitting(true);
      setError('');
      try {
        // the finished wizard is removed from history: back from the new trip goes to the tabs, not here
        navigation.reset(await createTrip(apiClient.post, onboardingData));
      } catch (e: any) {
        setError(e?.message ?? 'Something went wrong. Try again.');
      } finally {
        creating.current = false;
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
