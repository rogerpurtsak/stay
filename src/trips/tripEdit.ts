import { ApiError } from '../api/errors';
import { TripDetail, TripDraft, TripFilters } from './types';

export function draftOf(trip: TripDetail): TripDraft {
  return {
    locationName: trip.locationName,
    latitude: trip.latitude,
    longitude: trip.longitude,
    radiusKm: trip.radiusKm,
    guests: trip.guests,
    startDate: trip.startDate,
    endDate: trip.endDate,
  };
}

export type TripPatch = Partial<TripDraft>;

const sameCoord = (a: number | null, b: number | null) =>
  a == null || b == null ? a === b : Math.abs(a - b) < 1e-6;

/**
 * The PATCH body for what actually changed, and whether the server will reset the group's votes
 * (dates, destination or guests; a radius change alone keeps votes). Mirrors TripManagementService.
 */
export function diffTrip(original: TripDraft, draft: TripDraft): { patch: TripPatch; resetsVotes: boolean; changed: boolean } {
  const patch: TripPatch = {};
  const placeChanged = draft.locationName !== original.locationName
    || !sameCoord(draft.latitude, original.latitude) || !sameCoord(draft.longitude, original.longitude);
  if (placeChanged) {
    patch.locationName = draft.locationName;
    patch.latitude = draft.latitude;
    patch.longitude = draft.longitude;
  }
  const datesChanged = draft.startDate !== original.startDate || draft.endDate !== original.endDate;
  if (datesChanged) {
    patch.startDate = draft.startDate;
    patch.endDate = draft.endDate;
  }
  if (draft.guests !== original.guests) patch.guests = draft.guests;
  if (draft.radiusKm !== original.radiusKm) patch.radiusKm = draft.radiusKm;
  return {
    patch,
    resetsVotes: placeChanged || datesChanged || draft.guests !== original.guests,
    changed: Object.keys(patch).length > 0,
  };
}

/** Preset budgets per night (in the trip's currency). null = any price. */
export const BUDGET_OPTIONS: (number | null)[] = [null, 50, 100, 150, 250];
export const STAR_OPTIONS: (number | null)[] = [null, 3, 4, 5];

export function currencySymbol(currency: string): string {
  return ({ EUR: '€', USD: '$', GBP: '£' } as Record<string, string>)[currency] ?? `${currency} `;
}

export function budgetLabel(value: number | null, currency: string): string {
  return value == null ? 'Any' : `≤ ${currencySymbol(currency)}${value}`;
}

export function starsLabel(value: number | null): string {
  return value == null ? 'Any' : value === 5 ? '5★' : `${value}★+`;
}

export function filtersActive(f: TripFilters | null | undefined): boolean {
  return !!f && (f.maxPricePerNight != null || f.minStars != null || f.sort !== 'RECOMMENDED');
}

/** Short chip text for Trip Room, e.g. "≤ €150/night · 4★+ · Cheapest first"; null when no filter is set. */
export function filtersSummary(f: TripFilters | null | undefined): string | null {
  if (!f || !filtersActive(f)) return null;
  const parts: string[] = [];
  if (f.maxPricePerNight != null) parts.push(`${budgetLabel(f.maxPricePerNight, f.currency)}/night`);
  if (f.minStars != null) parts.push(starsLabel(f.minStars));
  if (f.sort === 'PRICE_ASC') parts.push('Cheapest first');
  return parts.join(' · ');
}

export type TripAction = 'edit' | 'filters' | 'share' | 'leave' | 'delete';

/** What the ⋯ menu offers: owners edit and delete; members leave; everyone filters and shares. */
export function tripActions(isOwner: boolean): TripAction[] {
  return isOwner ? ['edit', 'filters', 'share', 'delete'] : ['filters', 'share', 'leave'];
}

export function isTripDeleted(e: unknown): boolean {
  return e instanceof ApiError && (e.code === 'TRIP_DELETED' || e.status === 410);
}

export const TRIP_DELETED_MESSAGE = 'This trip was deleted by its owner.';
