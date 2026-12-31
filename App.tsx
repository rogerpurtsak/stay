import './global.css';
import { NavigationContainer, LinkingOptions } from '@react-navigation/native';
import { createNativeStackNavigator } from '@react-navigation/native-stack';
import { StatusBar } from 'expo-status-bar';
import { AuthProvider } from './src/auth/AuthContext';
import HomeScreen from './src/screens/HomeScreen';
import OnboardingScreen, { OnboardingData } from './src/screens/onboarding/OnboardingScreen';
import AuthScreen from './src/screens/AuthScreen';
import TripLandingScreen from './src/screens/TripLandingScreen';
import SwipeScreen from './src/screens/SwipeScreen';
import LikedScreen from './src/screens/LikedScreen';
import TripRoomScreen from './src/screens/TripRoomScreen';
import MatchesScreen from './src/screens/MatchesScreen';
import AddedItemsScreen from './src/screens/AddedItemsScreen';
import ActivityFeedScreen from './src/screens/ActivityFeedScreen';
import JoinTripScreen from './src/screens/JoinTripScreen';
import EditTripScreen from './src/screens/EditTripScreen';
import MainTabs from './src/navigation/MainTabs';

export type RootStackParamList = {
  Home: undefined;
  Onboarding: undefined;
  Auth: { onboardingData?: OnboardingData; joinInviteCode?: string };
  TripLanding: {
    tripId: string;
    inviteCode: string;
    locationName: string;
    startDate: string;
    endDate: string;
    guests: number;
  };
  Swipe: { tripId: string };
  Liked: { tripId: string };
  /** openFilters: open the filter sheet right away (e.g. from "No stays match your filters"). */
  TripRoom: { tripId: string; openFilters?: boolean };
  EditTrip: { tripId: string };
  Matches: { tripId: string };
  AddedItems: { tripId: string };
  ActivityFeed: { tripId: string };
  JoinTrip: { inviteCode?: string } | undefined;
  MainTabs: undefined;
};

const linking: LinkingOptions<RootStackParamList> = {
  prefixes: ['stay://', 'https://stay.app'],
  config: {
    // a cold-start invite link still has Home underneath it, so Back works and a signed-in user lands in the tabs
    initialRouteName: 'Home',
    screens: {
      JoinTrip: {
        path: 'join/:inviteCode',
        parse: { inviteCode: (code: string) => code.toLowerCase() },
      },
    },
  },
};

const Stack = createNativeStackNavigator<RootStackParamList>();

export default function App() {
  return (
    <AuthProvider>
      <NavigationContainer linking={linking}>
        <StatusBar style="auto" />
        <Stack.Navigator screenOptions={{ headerShown: false }} initialRouteName="Home">
          <Stack.Screen name="Home" component={HomeScreen} />
          <Stack.Screen name="Onboarding" component={OnboardingScreen} />
          <Stack.Screen name="Auth" component={AuthScreen} />
          <Stack.Screen name="JoinTrip" component={JoinTripScreen} />
          <Stack.Screen name="TripLanding" component={TripLandingScreen} />
          <Stack.Screen name="Swipe" component={SwipeScreen} />
          <Stack.Screen name="Liked" component={LikedScreen} />
          <Stack.Screen name="TripRoom" component={TripRoomScreen} />
          <Stack.Screen name="EditTrip" component={EditTripScreen} />
          <Stack.Screen name="Matches" component={MatchesScreen} />
          <Stack.Screen name="AddedItems" component={AddedItemsScreen} />
          <Stack.Screen name="ActivityFeed" component={ActivityFeedScreen} />
          <Stack.Screen name="MainTabs" component={MainTabs} />
        </Stack.Navigator>
      </NavigationContainer>
    </AuthProvider>
  );
}
