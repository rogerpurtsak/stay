import { Stay } from '../stays/types';

/** A minimal stay for unit tests; override what a test cares about. */
export function stay(overrides: Partial<Stay> = {}): Stay {
  return {
    id: 's1',
    name: 'Test Hotel',
    locationName: 'Testville',
    priceFrom: 100,
    rating: 4.3,
    description: null,
    bookingUrl: null,
    vibeTags: [],
    imageUrls: [],
    source: 'MOCK',
    currency: 'EUR',
    priceTotal: 300,
    priceCheckedAt: null,
    quoteStatus: 'CURRENT',
    nights: 3,
    taxStatus: 'UNKNOWN',
    extraFeesTotal: null,
    reviewCount: null,
    starRating: null,
    address: null,
    bookingAvailable: false,
    ...overrides,
  } as Stay;
}
