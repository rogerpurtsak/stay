package com.stay.trips;

import java.util.List;

/** Result of an edit: the trip as it is now and what happened to the group's votes. */
public record TripUpdateResponse(TripDetailResponse trip, List<String> changed, boolean votesReset, int removedStays) {}
