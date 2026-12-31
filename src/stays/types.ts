export type QuoteStatus = 'CURRENT' | 'EXPIRED' | 'UNAVAILABLE' | 'NONE';
export type StaySource = 'MOCK' | 'LITEAPI_SANDBOX';
export type TaxStatus = 'INCLUDED' | 'EXTRA_DUE_AT_PROPERTY' | 'UNKNOWN';

/**
 * A stay as the API returns it for one trip. Everything except identity and name can be null: the provider
 * does not always supply it and the app never invents it. Prices belong to the trip, not to the property.
 */
export type Stay = {
  id: string;
  name: string;
  locationName: string;
  latitude?: number | null;
  longitude?: number | null;
  /** Nightly estimate for the trip's dates (total / nights), or null when there is no current quote. */
  priceFrom: number | null;
  rating: number | null;
  description: string | null;
  bookingUrl: string | null;
  vibeTags: string[];
  imageUrls: string[];
  // additive, trip-scoped
  source: StaySource;
  currency: string | null;
  /** Whole party, whole stay. */
  priceTotal: number | null;
  /** Whole stay / nights / the trip's guests; what the budget filter compares. Null without a current price. */
  pricePerPersonNight?: number | null;
  priceCheckedAt: string | null;
  quoteStatus: QuoteStatus;
  nights: number | null;
  taxStatus: TaxStatus | null;
  extraFeesTotal: number | null;
  reviewCount: number | null;
  starRating: number | null;
  address: string | null;
  bookingAvailable: boolean;
  // What the price is for: the offered room for this trip's party. All null/empty when the provider doesn't say.
  guests?: number | null;
  roomName?: string | null;
  boardName?: string | null;
  refundable?: boolean | null;
  roomDescription?: string | null;
  beds?: string[];
  roomSizeSqm?: number | null;
  /** Photos of the offered room itself (not the building). */
  roomImageUrls?: string[];
};
