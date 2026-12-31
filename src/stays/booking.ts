import { canBook } from './format';
import { Stay } from './types';

export type BookingDeps = {
  openURL: (url: string) => Promise<unknown>;
  /** Fire-and-forget analytics report; its failure must never block or surface. */
  report: (tripId: string, stayId: string) => Promise<unknown>;
};

/**
 * Opens a stay's booking link and reports `booking_button_clicked`.
 * Sandbox (LiteAPI) and other non-bookable stays do nothing: no link, and no booking event.
 * Returns true if a booking link was opened.
 */
export function openBooking(stay: Stay, tripId: string | undefined, deps: BookingDeps): boolean {
  if (!canBook(stay) || !stay.bookingUrl) return false;
  if (tripId) {
    try {
      deps.report(tripId, stay.id).catch(() => {});
    } catch {
      // reporting is best-effort
    }
  }
  deps.openURL(stay.bookingUrl).catch(() => {});
  return true;
}

export const BOOKING_CLICK_EVENT = 'booking_button_clicked';
