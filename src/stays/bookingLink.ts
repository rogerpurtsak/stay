import { Linking } from 'react-native';
import { apiClient } from '../api/client';
import { BOOKING_CLICK_EVENT, openBooking } from './booking';
import { Stay } from './types';

/** App wiring for {@link openBooking}: opens the link with Linking and reports the click to the API. */
export function openStayBooking(stay: Stay, tripId?: string): boolean {
  return openBooking(stay, tripId, {
    openURL: url => Linking.openURL(url),
    report: (trip, stayId) => apiClient.post(`/api/trips/${trip}/events`, { type: BOOKING_CLICK_EVENT, stayId }),
  });
}
