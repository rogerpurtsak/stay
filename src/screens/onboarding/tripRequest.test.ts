import { tripRequestBody, OnboardingData } from '../../stays/tripRequest';

describe('tripRequestBody', () => {
  it('carries the selected destination coordinates, dates, radius and party size to the API', () => {
    const data: OnboardingData = {
      startDate: '2027-03-13',
      endDate: '2027-03-19',
      guests: 4,
      location: 'Tallinn, Estonia',
      latitude: 59.437,
      longitude: 24.7536,
      radiusKm: 10,
      vibe: 'City',
    };
    expect(tripRequestBody(data)).toEqual({
      locationName: 'Tallinn, Estonia',
      latitude: 59.437,
      longitude: 24.7536,
      radiusKm: 10,
      guests: 4,
      vibe: 'City',
      startDate: '2027-03-13',
      endDate: '2027-03-19',
    });
  });
});
