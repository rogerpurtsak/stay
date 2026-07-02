import { View, Text, TouchableOpacity } from 'react-native';
import { useNavigation } from '@react-navigation/native';
import { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { Ionicons } from '@expo/vector-icons';
import { RootStackParamList } from '../../App';

export type ActiveTab = 'home' | 'swipe' | 'trips' | 'profile';

const TABS: Array<{
  key: ActiveTab;
  label: string;
  icon: keyof typeof Ionicons.glyphMap;
  activeIcon: keyof typeof Ionicons.glyphMap;
  tabScreen: string;
}> = [
  { key: 'home', label: 'Home', icon: 'home-outline', activeIcon: 'home', tabScreen: 'HomeTab' },
  { key: 'swipe', label: 'Swipe', icon: 'layers-outline', activeIcon: 'layers', tabScreen: 'SwipeTab' },
  { key: 'trips', label: 'Trips', icon: 'map-outline', activeIcon: 'map', tabScreen: 'TripsTab' },
  { key: 'profile', label: 'Profile', icon: 'person-outline', activeIcon: 'person', tabScreen: 'ProfileTab' },
];

export default function BottomNavBar({ active }: { active: ActiveTab }) {
  const navigation = useNavigation<NativeStackNavigationProp<RootStackParamList>>();

  return (
    <View style={{
      flexDirection: 'row',
      backgroundColor: '#ffffff',
      borderTopWidth: 1,
      borderTopColor: '#F3F4F6',
      paddingTop: 8,
      paddingBottom: 8,
      height: 64,
    }}>
      {TABS.map(tab => {
        const isActive = tab.key === active;
        return (
          <TouchableOpacity
            key={tab.key}
            onPress={() => {
              if (tab.key === active) return;
              (navigation as any).navigate('MainTabs', { screen: tab.tabScreen });
            }}
            style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}
            activeOpacity={0.7}
          >
            <Ionicons
              name={isActive ? tab.activeIcon : tab.icon}
              size={22}
              color={isActive ? '#000000' : '#9CA3AF'}
            />
            <Text style={{
              fontSize: 11,
              fontWeight: '600',
              marginTop: 2,
              color: isActive ? '#000000' : '#9CA3AF',
            }}>
              {tab.label}
            </Text>
          </TouchableOpacity>
        );
      })}
    </View>
  );
}
