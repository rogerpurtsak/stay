export type TripSort = 'RECOMMENDED' | 'PRICE_ASC';

export type TripFilters = {
  /** Budget range per person per night (whole stay / nights / guests) in `currency`; null = no bound. */
  minPricePerPerson: number | null;
  maxPricePerPerson: number | null;
  /** Minimum star class 1–5; null = any. */
  minStars: number | null;
  sort: TripSort;
  currency: string;
};

export type TripDetail = {
  tripId: string;
  inviteCode: string;
  locationName: string;
  guests: number;
  startDate: string;
  endDate: string;
  members: Array<{ id: string; displayName: string; isGuest: boolean }>;
  radiusKm: number;
  latitude: number | null;
  longitude: number | null;
  viewerIsOwner: boolean;
  filters: TripFilters;
};

/** The editable part of a trip. */
export type TripDraft = {
  locationName: string;
  latitude: number | null;
  longitude: number | null;
  radiusKm: number;
  guests: number;
  startDate: string;
  endDate: string;
};

export type TripUpdateResponse = {
  trip: TripDetail;
  changed: string[];
  votesReset: boolean;
  removedStays: number;
};
