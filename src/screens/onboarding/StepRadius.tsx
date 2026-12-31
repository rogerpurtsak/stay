import { useState } from 'react';
import { View, Text, TouchableOpacity } from 'react-native';
import { OnboardingData } from './OnboardingScreen';

type Props = {
  onNext: (data: Partial<OnboardingData>) => void;
  /** Pre-filled values when the step is reused to edit an existing trip. */
  initial?: Partial<OnboardingData>;
  submitLabel?: string;
};

const OPTIONS = [10, 25, 50, 100];

export default function StepRadius({ onNext, initial, submitLabel = 'Next' }: Props) {
  const [radiusKm, setRadiusKm] = useState(initial?.radiusKm ?? 25);
  // an existing trip may have a radius that is not one of the presets
  const options = OPTIONS.includes(radiusKm) ? OPTIONS : [...OPTIONS, radiusKm].sort((a, b) => a - b);

  return (
    <View className="flex-1">
      <Text className="text-3xl font-bold mb-2">Search radius</Text>
      <Text className="text-gray-500 mb-8">How far from the city center?</Text>

      <View className="gap-3 mb-8">
        {options.map(r => (
          <TouchableOpacity
            key={r}
            onPress={() => setRadiusKm(r)}
            className={`py-4 rounded-2xl items-center border ${
              radiusKm === r ? 'bg-black border-black' : 'border-gray-200'
            }`}
          >
            <Text className={`font-medium text-base ${radiusKm === r ? 'text-white' : 'text-black'}`}>
              {r} km
            </Text>
          </TouchableOpacity>
        ))}
      </View>

      <TouchableOpacity
        onPress={() => onNext({ radiusKm })}
        className="py-4 rounded-2xl items-center bg-black"
      >
        <Text className="font-semibold text-base text-white">{submitLabel}</Text>
      </TouchableOpacity>
    </View>
  );
}
