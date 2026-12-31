package com.stay.trips;

import com.stay.tripmembers.MemberResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Trip as shown in Trip Room. {@code viewerIsOwner} is computed for the caller (false when anonymous) so the
 * app can show owner-only actions without exposing user ids. Coordinates and radius let the owner edit the trip.
 */
public record TripDetailResponse(
    UUID tripId,
    String inviteCode,
    String locationName,
    int guests,
    LocalDate startDate,
    LocalDate endDate,
    List<MemberResponse> members,
    // --- additive (#57) ---
    int radiusKm,
    BigDecimal latitude,
    BigDecimal longitude,
    boolean viewerIsOwner,
    TripFilters filters
) {}
