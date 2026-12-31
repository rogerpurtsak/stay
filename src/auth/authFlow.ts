import { ApiError } from '../api/errors';
import { OnboardingData, tripRequestBody } from '../stays/tripRequest';

/**
 * Navigation targets after a trip is created or joined (issue #48), as `navigation.reset` states.
 *
 * The finished onboarding wizard, the auth form and the join form are dropped from history: going back from the
 * new trip lands on the app's tabs, never on a completed form whose resubmission would create a second trip
 * or try to log in again.
 */
export type TripLandingParams = {
  tripId: string;
  inviteCode: string;
  locationName: string;
  startDate: string;
  endDate: string;
  guests: number;
};

export type ResetState =
  | { index: 1; routes: [{ name: 'MainTabs' }, { name: 'TripLanding'; params: TripLandingParams }] }
  | { index: 1; routes: [{ name: 'MainTabs' }, { name: 'TripRoom'; params: { tripId: string } }] }
  | { index: 0; routes: [{ name: 'MainTabs' }] };

export function tripLandingState(params: TripLandingParams): ResetState {
  return { index: 1, routes: [{ name: 'MainTabs' }, { name: 'TripLanding', params }] };
}

export function tripRoomState(tripId: string): ResetState {
  return { index: 1, routes: [{ name: 'MainTabs' }, { name: 'TripRoom', params: { tripId } }] };
}

export function homeState(): ResetState {
  return { index: 0, routes: [{ name: 'MainTabs' }] };
}

type Post = <T>(path: string, body?: unknown) => Promise<T>;

/** Invite codes are 6 lowercase hex characters; links and pasted text may add spaces or capitals. */
export function normalizeInviteCode(raw: string): string {
  return raw.trim().toLowerCase().replace(/\s+/g, '');
}

export async function createTrip(post: Post, data: OnboardingData): Promise<ResetState> {
  const trip = await post<{ tripId: string; inviteCode: string }>('/api/trips', tripRequestBody(data));
  return tripLandingState({
    tripId: trip.tripId,
    inviteCode: trip.inviteCode,
    locationName: data.location,
    startDate: data.startDate,
    endDate: data.endDate,
    guests: data.guests,
  });
}

export async function joinTrip(post: Post, inviteCode: string): Promise<ResetState> {
  const trip = await post<{ tripId: string }>(`/api/trips/${normalizeInviteCode(inviteCode)}/join`, {});
  return tripRoomState(trip.tripId);
}

/** What to do once the user is signed in: create the pending trip, join the pending invite, or go home. */
export function afterAuth(
  post: Post,
  pending: { onboardingData?: OnboardingData; joinInviteCode?: string },
): Promise<ResetState> {
  if (pending.joinInviteCode) return joinTrip(post, pending.joinInviteCode);
  if (pending.onboardingData) return createTrip(post, pending.onboardingData);
  return Promise.resolve(homeState());
}

/** User-facing text for a failed join. */
export function joinErrorMessage(e: unknown): string {
  if (e instanceof ApiError) {
    if (e.status === 404) return 'No trip found with that code. Check the code and try again.';
    if (e.status === 410 || e.code === 'TRIP_DELETED') return 'This trip was deleted by its owner.';
    if (e.status === 0) return e.message;
  }
  return (e as { message?: string })?.message ?? 'Could not join the trip. Try again.';
}

/** User-facing text when sign-in worked but the follow-up step (create/join) did not. */
export function postAuthErrorMessage(e: unknown, pending: { joinInviteCode?: string }): string {
  const reason = pending.joinInviteCode ? joinErrorMessage(e) : (e as { message?: string })?.message ?? 'Something went wrong.';
  const what = pending.joinInviteCode ? 'join the trip' : 'create your trip';
  return `You're signed in, but we couldn't ${what}: ${reason}`;
}
