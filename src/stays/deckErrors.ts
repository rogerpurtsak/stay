import { ApiError } from '../api/errors';

export type DeckErrorView = {
  title: string;
  message: string;
  /** Show "Try again". Otherwise the user has to fix the trip (create a new one). */
  retryable: boolean;
  /** The trip is gone (deleted by its owner): the only way out is back to My Trips. */
  tripGone?: boolean;
};

/** Maps a failed deck/refresh call to something the user can act on. Never suggests the data is merely empty. */
export function describeDeckError(error: unknown): DeckErrorView {
  if (error instanceof ApiError) {
    switch (error.code) {
      case 'TRIP_LOCATION_MISSING':
        return {
          title: 'This trip has no map location',
          message: 'It was created before locations were supported. Create a new trip and pick your destination from the search.',
          retryable: false,
        };
      case 'TRIP_DATES_PAST':
        return {
          title: 'These dates have passed',
          message: 'Create a new trip with future dates to see stays and prices.',
          retryable: false,
        };
      case 'TRIP_INVALID':
        return { title: 'This trip can’t be searched', message: error.message, retryable: false };
      case 'STAY_PROVIDER_AUTH':
      case 'STAY_PROVIDER_REJECTED':
      case 'STAY_PROVIDER_BAD_RESPONSE':
      case 'STAY_PROVIDER_NOT_SANDBOX':
        return {
          title: 'Stay search is misconfigured',
          message: 'The accommodation provider could not be used. This needs attention from whoever runs the server.',
          retryable: false,
        };
      case 'STAY_PROVIDER_RATE_LIMITED':
      case 'STAY_PROVIDER_UNAVAILABLE':
        return {
          title: 'Stay search is temporarily unavailable',
          message: 'We couldn’t reach the accommodation provider. Nothing was lost — try again in a moment.',
          retryable: true,
        };
      case 'TRIP_DELETED':
        return {
          title: 'This trip was deleted',
          message: 'Its owner deleted it, so its stays and votes are no longer available.',
          retryable: false,
          tripGone: true,
        };
      case 'TRIP_CHANGED':
        return {
          title: 'The trip just changed',
          message: 'Someone edited this trip while we were searching. Try again to see the new stays.',
          retryable: true,
        };
      case 'NOT_A_TRIP_MEMBER':
        return { title: 'You’re not in this trip', message: 'Join it with an invite code first.', retryable: false };
      case 'AUTH_REQUIRED':
        return { title: 'Please log in', message: 'Log in to see this trip’s stays.', retryable: false };
    }
    if (error.status === 0) {
      return { title: 'No connection', message: 'Check your connection and try again.', retryable: true };
    }
    return { title: 'Couldn’t load stays', message: error.message, retryable: error.retryable };
  }
  return { title: 'Couldn’t load stays', message: 'Something went wrong. Try again.', retryable: true };
}
