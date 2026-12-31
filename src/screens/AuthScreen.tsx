import { useRoute, RouteProp, useNavigation } from '@react-navigation/native';
import { RootStackParamList } from '../../App';
import { useRef, useState } from 'react';
import { View, Text, TouchableOpacity, TextInput, ActivityIndicator } from 'react-native';
import { OnboardingData } from './onboarding/OnboardingScreen';
import { apiClient } from '../api/client';
import { useAuth } from '../auth/AuthContext';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { afterAuth, postAuthErrorMessage } from '../auth/authFlow';

type AuthScreenRoute = RouteProp<RootStackParamList, 'Auth'>;
type AuthResponse = {
  token: string;
  userId: string;
  displayName: string;
};
type Pending = { onboardingData?: OnboardingData; joinInviteCode?: string };

/**
 * Sign in (or register), then finish what brought the user here: create the trip from onboarding or join the invite.
 * One submission at a time. If sign-in worked but the follow-up failed, the button retries only the follow-up,
 * so the account is never registered twice and a trip is never created twice by a double tap.
 */
function useAuthSubmit(pending: Pending) {
  const { user, login } = useAuth();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState('');
  const [signedIn, setSignedIn] = useState(false);
  const busy = useRef(false);

  const submit = async (authenticate: () => Promise<AuthResponse>) => {
    if (busy.current) return;
    busy.current = true;
    setSubmitting(true);
    setError('');
    let authed = signedIn && !!user;
    try {
      if (!authed) {
        const response = await authenticate();
        await login(response.token, response.userId, response.displayName);
        authed = true;
        setSignedIn(true);
      }
      const state = await afterAuth(apiClient.post, pending);
      navigation.reset(state);
    } catch (e: any) {
      setError(authed ? postAuthErrorMessage(e, pending) : e?.message ?? 'Something went wrong. Try again.');
    } finally {
      busy.current = false;
      setSubmitting(false);
    }
  };

  return { submit, submitting, error, setError, signedIn: signedIn && !!user };
}

function SubmitButton({ label, submitting, onPress }: { label: string; submitting: boolean; onPress: () => void }) {
  return (
    <TouchableOpacity
      onPress={onPress}
      disabled={submitting}
      className="bg-black py-4 rounded-2xl items-center"
      style={{ opacity: submitting ? 0.7 : 1 }}
    >
      {submitting ? <ActivityIndicator color="white" /> : <Text className="text-white font-semibold text-base">{label}</Text>}
    </TouchableOpacity>
  );
}

function continueLabel(pending: Pending) {
  return pending.joinInviteCode ? 'Try joining again' : pending.onboardingData ? 'Try creating the trip again' : 'Continue';
}

type AuthSubmit = ReturnType<typeof useAuthSubmit>;

function LoginForm({ pending, auth }: { pending: Pending; auth: AuthSubmit }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const { submit, submitting, error, setError, signedIn } = auth;

  const handleSubmit = () =>
    submit(() => apiClient.post<AuthResponse>('/api/auth/login', { email: email.trim(), password }));

  return (
    <View>
      {!signedIn && (
        <>
          <TextInput
            className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
            placeholder="Email"
            value={email}
            onChangeText={t => { setEmail(t); setError(''); }}
            autoCapitalize="none"
            autoComplete="email"
            keyboardType="email-address"
          />
          <TextInput
            className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
            placeholder="Password"
            value={password}
            onChangeText={t => { setPassword(t); setError(''); }}
            secureTextEntry
          />
        </>
      )}
      {error ? <Text className="text-red-500 text-sm mb-3 -mt-1">{error}</Text> : null}
      <SubmitButton label={signedIn ? continueLabel(pending) : 'Log in'} submitting={submitting} onPress={handleSubmit} />
    </View>
  );
}

function RegisterForm({ pending, auth }: { pending: Pending; auth: AuthSubmit }) {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [displayName, setDisplayName] = useState('');
  const { submit, submitting, error, setError, signedIn } = auth;

  const handleSubmit = () =>
    submit(() => apiClient.post<AuthResponse>('/api/auth/register', { displayName: displayName.trim(), email: email.trim(), password }));

  return (
    <View>
      {!signedIn && (
        <>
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
            autoComplete="email"
            keyboardType="email-address"
          />
          <TextInput
            className="border border-gray-200 rounded-xl px-4 py-3 mb-4 text-base"
            placeholder="Password"
            value={password}
            onChangeText={t => { setPassword(t); setError(''); }}
            secureTextEntry
          />
        </>
      )}
      {error ? <Text className="text-red-500 text-sm mb-3 -mt-1">{error}</Text> : null}
      <SubmitButton label={signedIn ? continueLabel(pending) : 'Create account'} submitting={submitting} onPress={handleSubmit} />
    </View>
  );
}

export default function AuthScreen() {
  const route = useRoute<AuthScreenRoute>();
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();
  const { onboardingData, joinInviteCode } = route.params ?? {};
  const pending: Pending = { onboardingData, joinInviteCode };
  // someone with a pending trip is usually new: start on Register; plain "Log in" starts on Log in
  const [isLogin, setIsLogin] = useState(!onboardingData);
  // shared by both tabs, so switching tabs after signing in cannot register or log in a second time
  const auth = useAuthSubmit(pending);

  return (
    <View className="flex-1 bg-white px-6 pt-14">
      <TouchableOpacity onPress={() => (navigation.canGoBack() ? navigation.goBack() : navigation.navigate('Home'))} className="mb-6">
        <Text className="text-gray-400 text-base">← Back</Text>
      </TouchableOpacity>

      {(onboardingData || joinInviteCode) && (
        <Text className="text-gray-500 mb-4">
          {joinInviteCode
            ? `Sign in to join the trip (code ${joinInviteCode}).`
            : `Sign in to create your trip to ${onboardingData!.location}.`}
        </Text>
      )}

      {!auth.signedIn && (
        <View className="flex-row gap-6 mb-8">
          <TouchableOpacity onPress={() => { setIsLogin(true); auth.setError(''); }} disabled={auth.submitting}>
            <Text className={isLogin ? 'text-xl font-bold' : 'text-xl text-gray-400'}>Log in</Text>
          </TouchableOpacity>
          <TouchableOpacity onPress={() => { setIsLogin(false); auth.setError(''); }} disabled={auth.submitting}>
            <Text className={!isLogin ? 'text-xl font-bold' : 'text-xl text-gray-400'}>Register</Text>
          </TouchableOpacity>
        </View>
      )}

      {isLogin ? <LoginForm pending={pending} auth={auth} /> : <RegisterForm pending={pending} auth={auth} />}
    </View>
  );
}
