import { ApiError } from '../api/errors';
import { describeDeckError } from './deckErrors';

describe('describeDeckError', () => {
  it('turns provider outages into a retryable error, never an empty deck', () => {
    const v = describeDeckError(new ApiError('Accommodation provider timed out. Please try again.', 503, 'STAY_PROVIDER_UNAVAILABLE'));
    expect(v.retryable).toBe(true);
    expect(v.title).toMatch(/temporarily unavailable/i);
  });

  it('does not offer retry for credential/config problems', () => {
    expect(describeDeckError(new ApiError('x', 502, 'STAY_PROVIDER_AUTH')).retryable).toBe(false);
  });

  it('asks the user to recreate legacy trips without a location or with past dates', () => {
    const noLoc = describeDeckError(new ApiError('x', 422, 'TRIP_LOCATION_MISSING'));
    expect(noLoc.retryable).toBe(false);
    expect(noLoc.message).toMatch(/Create a new trip/);
    expect(describeDeckError(new ApiError('x', 422, 'TRIP_DATES_PAST')).retryable).toBe(false);
  });

  it('treats network failures as retryable', () => {
    expect(describeDeckError(new ApiError('offline', 0, 'NETWORK')).retryable).toBe(true);
    expect(describeDeckError(new Error('boom')).retryable).toBe(true);
  });
});

describe('trip management errors (#57)', () => {
  const { describeDeckError } = require('./deckErrors');
  const { ApiError } = require('../api/errors');

  it('a deleted trip is final and leads back to My Trips', () => {
    const v = describeDeckError(new ApiError('This trip was deleted by its owner', 410, 'TRIP_DELETED'));
    expect(v.title).toBe('This trip was deleted');
    expect(v.retryable).toBe(false);
    expect(v.tripGone).toBe(true);
  });

  it('a trip edited during the search can simply be retried', () => {
    const v = describeDeckError(new ApiError('changed', 503, 'TRIP_CHANGED'));
    expect(v.retryable).toBe(true);
    expect(v.tripGone).toBeFalsy();
  });
});
