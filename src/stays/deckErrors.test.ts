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
