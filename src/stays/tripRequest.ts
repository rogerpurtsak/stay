export function tripRequestBody(d: OnboardingData) {
  return {
    locationName: d.location,
    latitude: d.latitude,
    longitude: d.longitude,
    radiusKm: d.radiusKm,
    guests: d.guests,
    vibe: d.vibe,
    startDate: d.startDate,
    endDate: d.endDate,
  };
}

export type OnboardingData = {
  startDate: string;
  endDate: string;
  guests: number;
  location: string;
  /** Coordinates of the destination chosen in the location step (WGS84). Required to search for stays. */
  latitude: number;
  longitude: number;
  radiusKm: number;
  vibe: string;
};
