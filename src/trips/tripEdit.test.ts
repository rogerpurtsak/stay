import { ApiError } from '../api/errors';
import { budgetLabel, diffTrip, draftOf, filtersActive, filtersSummary, isTripDeleted, starsLabel, tripActions } from './tripEdit';
import { TripDetail, TripFilters } from './types';

const noFilters: TripFilters = { maxPricePerNight: null, minStars: null, sort: 'RECOMMENDED', currency: 'EUR' };
const trip: TripDetail = {
  tripId: 't1', inviteCode: 'abc123', locationName: 'Tallinn, Estonia', guests: 2,
  startDate: '2027-05-01', endDate: '2027-05-04', members: [], radiusKm: 10,
  latitude: 59.437, longitude: 24.7536, viewerIsOwner: true, filters: noFilters,
};

describe('diffTrip', () => {
  const original = draftOf(trip);

  it('sends nothing when nothing changed', () => {
    expect(diffTrip(original, { ...original })).toEqual({ patch: {}, resetsVotes: false, changed: false });
    // float noise from the server's NUMERIC(9,6) is not a change
    expect(diffTrip(original, { ...original, latitude: 59.4370000001 }).changed).toBe(false);
  });

  it('a radius change alone keeps votes', () => {
    expect(diffTrip(original, { ...original, radiusKm: 25 })).toEqual({ patch: { radiusKm: 25 }, resetsVotes: false, changed: true });
  });

  it('dates, guests or destination reset votes and are sent as a whole', () => {
    expect(diffTrip(original, { ...original, endDate: '2027-05-06' }))
      .toEqual({ patch: { startDate: '2027-05-01', endDate: '2027-05-06' }, resetsVotes: true, changed: true });
    expect(diffTrip(original, { ...original, guests: 3 }).resetsVotes).toBe(true);
    expect(diffTrip(original, { ...original, locationName: 'Tartu, Estonia', latitude: 58.38, longitude: 26.72 }).patch)
      .toEqual({ locationName: 'Tartu, Estonia', latitude: 58.38, longitude: 26.72 });
  });
});

describe('filters', () => {
  it('summarises only active filters', () => {
    expect(filtersSummary(noFilters)).toBeNull();
    expect(filtersActive(noFilters)).toBe(false);
    expect(filtersSummary({ ...noFilters, maxPricePerNight: 150, minStars: 4, sort: 'PRICE_ASC' }))
      .toBe('≤ €150/night · 4★+ · Cheapest first');
    expect(filtersSummary({ ...noFilters, sort: 'PRICE_ASC' })).toBe('Cheapest first');
    expect(filtersSummary({ ...noFilters, currency: 'SEK', maxPricePerNight: 900 })).toBe('≤ SEK 900/night');
  });

  it('labels the options', () => {
    expect(budgetLabel(null, 'EUR')).toBe('Any');
    expect(budgetLabel(100, 'USD')).toBe('≤ $100');
    expect(starsLabel(null)).toBe('Any');
    expect(starsLabel(4)).toBe('4★+');
    expect(starsLabel(5)).toBe('5★');
  });
});

describe('trip menu', () => {
  it('owners edit and delete, members leave, both filter and share', () => {
    expect(tripActions(true)).toEqual(['edit', 'filters', 'share', 'delete']);
    expect(tripActions(false)).toEqual(['filters', 'share', 'leave']);
  });

  it('recognises a deleted trip', () => {
    expect(isTripDeleted(new ApiError('This trip was deleted by its owner', 410, 'TRIP_DELETED'))).toBe(true);
    expect(isTripDeleted(new ApiError('Trip not found', 404))).toBe(false);
    expect(isTripDeleted(new Error('x'))).toBe(false);
  });
});
