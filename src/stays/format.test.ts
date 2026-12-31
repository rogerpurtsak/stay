import { canBook, formatMoney, galleryUrls, hasExpiredQuotes, priceSummary, ratingLabel, roomSummary } from './format';
import { Stay } from './types';

const base: Stay = {
  id: 's1',
  name: 'Test Hotel',
  locationName: 'Testville, Spain',
  priceFrom: 100,
  rating: 4.3,
  description: null,
  bookingUrl: null,
  vibeTags: [],
  imageUrls: [],
  source: 'LITEAPI_SANDBOX',
  currency: 'EUR',
  priceTotal: 600,
  priceCheckedAt: '2027-01-01T00:00:00Z',
  quoteStatus: 'CURRENT',
  nights: 6,
  taxStatus: 'UNKNOWN',
  extraFeesTotal: null,
  reviewCount: 120,
  starRating: 4,
  address: null,
  bookingAvailable: false,
};

describe('priceSummary', () => {
  it('shows the whole-party total with a nightly estimate and nights', () => {
    const p = priceSummary(base);
    expect(p.primary).toBe('€600 total');
    expect(p.secondary).toBe('≈ €100 / night · 6 nights');
    expect(p.hasPrice).toBe(true);
  });

  it('with several guests shows the per-person nightly price the budget filter uses', () => {
    expect(priceSummary({ ...base, guests: 2, pricePerPersonNight: 50 }).secondary).toBe('≈ €50 / person / night · 6 nights');
    expect(priceSummary({ ...base, guests: 1, pricePerPersonNight: 100 }).secondary).toBe('≈ €100 / night · 6 nights');
    expect(priceSummary({ ...base, guests: 2, pricePerPersonNight: null }).secondary).toBe('≈ €100 / night · 6 nights');
  });

  it('is currency-aware, not hardcoded to euros', () => {
    const p = priceSummary({ ...base, currency: 'USD', priceTotal: 1234.5, priceFrom: 205.75 });
    expect(p.primary).toBe('$1,234.50 total');
    expect(p.secondary).toContain('$205.75');
  });

  it('never claims all-in when taxes are unknown, and surfaces extra fees', () => {
    expect(priceSummary(base).note).toBe('Taxes & fees may not be included');
    const extra = priceSummary({ ...base, taxStatus: 'EXTRA_DUE_AT_PROPERTY', extraFeesTotal: 12.5 });
    expect(extra.note).toBe('+ €12.50 fees payable at the property');
    expect(priceSummary({ ...base, taxStatus: 'INCLUDED' }).note).toBeNull();
    expect(priceSummary({ ...base, source: 'MOCK', taxStatus: 'UNKNOWN' }).note).toBeNull();
  });

  it('does not present expired or unavailable quotes as current prices', () => {
    const expired = priceSummary({ ...base, quoteStatus: 'EXPIRED', priceTotal: null, priceFrom: null });
    expect(expired.hasPrice).toBe(false);
    expect(expired.primary).toBe('Price expired');

    const gone = priceSummary({ ...base, quoteStatus: 'UNAVAILABLE', priceTotal: null, priceFrom: null });
    expect(gone.hasPrice).toBe(false);
    expect(gone.primary).toBe('Not available');
  });

  it('tolerates missing optional fields', () => {
    const p = priceSummary({ ...base, quoteStatus: 'NONE', priceTotal: null, priceFrom: null, nights: null });
    expect(p.primary).toBe('Price unavailable');
    expect(priceSummary({ ...base, nights: null }).secondary).toBe('≈ €100 / night');
    expect(priceSummary({ ...base, nights: 1 }).secondary).toContain('1 night');
    expect(priceSummary({ ...base, nights: 1 }).secondary).not.toContain('nights');
  });
});

describe('booking and labels', () => {
  it('never offers booking for sandbox cards, even if a link is present', () => {
    expect(canBook({ ...base, bookingAvailable: true, bookingUrl: 'https://example.com' })).toBe(false);
  });

  it('keeps the existing demo booking link behaviour', () => {
    expect(canBook({ ...base, source: 'MOCK', bookingAvailable: true, bookingUrl: 'https://www.booking.com' })).toBe(true);
    expect(canBook({ ...base, source: 'MOCK', bookingAvailable: false, bookingUrl: null })).toBe(false);
  });

  it('formats guest rating separately from stars and omits it when unknown', () => {
    expect(ratingLabel(base)).toBe('★ 4.3/10 (120)');          // sandbox ratings are out of 10
    expect(ratingLabel({ ...base, source: 'MOCK' })).toBe('★ 4.3 (120)');
    expect(ratingLabel({ rating: null, reviewCount: 5 })).toBeNull();
    expect(ratingLabel({ rating: 4, reviewCount: null })).toBe('★ 4');
  });

  it('detects expired quotes in a deck', () => {
    expect(hasExpiredQuotes([base])).toBe(false);
    expect(hasExpiredQuotes([base, { ...base, quoteStatus: 'EXPIRED' }])).toBe(true);
  });

  it('formats money with an unknown currency without throwing', () => {
    expect(() => formatMoney(10, 'NOPE')).not.toThrow();
  });
});

describe('room personalisation', () => {
  const withRoom: Stay = {
    ...base,
    guests: 2,
    roomName: 'Double Room',
    boardName: 'Breakfast Included',
    refundable: true,
    beds: ['2 × Twin bed'],
    roomSizeSqm: 22,
    roomImageUrls: ['https://i/room1.jpg', 'https://i/room2.jpg'],
    imageUrls: ['https://i/building.jpg', 'https://i/room1.jpg', 'https://i/lobby.jpg'],
  };

  it('describes the offered room for the trip party', () => {
    expect(roomSummary(withRoom)).toEqual({
      title: 'Double Room',
      details: 'Breakfast Included · Free cancellation · for 2 guests',
      facts: '2 × Twin bed · 22 m²',
    });
    expect(roomSummary({ ...withRoom, refundable: false, guests: 1 })!.details).toBe('Breakfast Included · Non-refundable · for 1 guest');
  });

  it('shows nothing rather than inventing a room', () => {
    expect(roomSummary({ ...withRoom, roomName: null })).toBeNull();
    expect(roomSummary({ ...withRoom, quoteStatus: 'EXPIRED' })).toBeNull();
    expect(roomSummary({ ...withRoom, refundable: null, boardName: null, guests: null, beds: [], roomSizeSqm: null })!.facts).toBeNull();
  });

  it('puts the room photos first, de-duplicated, before the property photos', () => {
    expect(galleryUrls(withRoom)).toEqual([
      'https://i/room1.jpg', 'https://i/room2.jpg', 'https://i/building.jpg', 'https://i/lobby.jpg',
    ]);
    expect(galleryUrls({ imageUrls: ['a'] })).toEqual(['a']);
    expect(galleryUrls({ imageUrls: [], roomImageUrls: undefined })).toEqual([]);
  });
});
