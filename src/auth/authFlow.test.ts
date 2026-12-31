import { afterAuth, createTrip, homeState, joinErrorMessage, joinTrip, normalizeInviteCode, postAuthErrorMessage } from './authFlow';
import { ApiError } from '../api/errors';
import { OnboardingData } from '../stays/tripRequest';

const onboarding: OnboardingData = {
  startDate: '2027-05-01', endDate: '2027-05-04', guests: 4, location: 'Tallinn, Estonia',
  latitude: 59.437, longitude: 24.7536, radiusKm: 10, vibe: 'Any',
};

function api(responses: Record<string, unknown>) {
  const calls: { path: string; body: unknown }[] = [];
  const post = jest.fn(async (path: string, body?: unknown) => {
    calls.push({ path, body });
    if (!(path in responses)) throw new ApiError('Trip not found', 404);
    return responses[path];
  }) as unknown as <T>(path: string, body?: unknown) => Promise<T>;
  return { post, calls };
}

describe('after sign-in', () => {
  it('creates the pending trip once and resets to [tabs, trip landing] so back never returns to the wizard', async () => {
    const { post, calls } = api({ '/api/trips': { tripId: 't1', inviteCode: 'abc123' } });
    const state = await afterAuth(post, { onboardingData: onboarding });
    expect(calls).toHaveLength(1);
    expect(calls[0].body).toMatchObject({ locationName: 'Tallinn, Estonia', latitude: 59.437, guests: 4, radiusKm: 10 });
    expect(state).toEqual({
      index: 1,
      routes: [
        { name: 'MainTabs' },
        { name: 'TripLanding', params: { tripId: 't1', inviteCode: 'abc123', locationName: 'Tallinn, Estonia', startDate: '2027-05-01', endDate: '2027-05-04', guests: 4 } },
      ],
    });
  });

  it('joins a pending invite (normalised) and resets to [tabs, trip room]; join wins over onboarding', async () => {
    const { post, calls } = api({ '/api/trips/abc123/join': { tripId: 't9' } });
    const state = await afterAuth(post, { joinInviteCode: ' ABC123 ', onboardingData: onboarding });
    expect(calls).toEqual([{ path: '/api/trips/abc123/join', body: {} }]);
    expect(state).toEqual({ index: 1, routes: [{ name: 'MainTabs' }, { name: 'TripRoom', params: { tripId: 't9' } }] });
  });

  it('with nothing pending goes to the tabs without calling the API', async () => {
    const { post, calls } = api({});
    expect(await afterAuth(post, {})).toEqual(homeState());
    expect(calls).toHaveLength(0);
  });

  it('propagates a failed join/create so the screen can offer a retry of just that step', async () => {
    const { post } = api({});
    await expect(joinTrip(post, 'nope00')).rejects.toBeInstanceOf(ApiError);
    await expect(createTrip(post, onboarding)).rejects.toBeInstanceOf(ApiError);
  });
});

describe('messages', () => {
  it('explains an unknown invite code and keeps connectivity messages', () => {
    expect(joinErrorMessage(new ApiError('Trip not found', 404))).toMatch(/No trip found with that code/);
    expect(joinErrorMessage(new ApiError('Could not reach the server. Check your connection.', 0, 'NETWORK'))).toMatch(/Could not reach/);
    expect(joinErrorMessage(new Error('x'))).toBe('x');
  });

  it('tells the user they are already signed in when only the follow-up failed', () => {
    expect(postAuthErrorMessage(new ApiError('Trip not found', 404), { joinInviteCode: 'abc123' }))
      .toBe("You're signed in, but we couldn't join the trip: No trip found with that code. Check the code and try again.");
    expect(postAuthErrorMessage(new ApiError('Dates must be in the future', 422), {}))
      .toBe("You're signed in, but we couldn't create your trip: Dates must be in the future");
  });

  it('normalises invite codes from links and pasted text', () => {
    expect(normalizeInviteCode('  Ab C1 23\n')).toBe('abc123');
  });
});

describe('deleted trips (#57)', () => {
  it('an invite for a deleted trip says so instead of "not found"', () => {
    expect(joinErrorMessage(new ApiError('This trip was deleted by its owner', 410, 'TRIP_DELETED'))).toBe('This trip was deleted by its owner.');
  });
});
