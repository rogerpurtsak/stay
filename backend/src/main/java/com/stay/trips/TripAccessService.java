package com.stay.trips;

import com.stay.common.ResourceNotFoundException;
import com.stay.common.StayApiException;
import com.stay.tripmembers.TripMemberRepository;
import com.stay.users.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/**
 * Trip access checks shared by every trip route. A soft-deleted trip answers 410 TRIP_DELETED everywhere,
 * so members holding an old screen or invite link get a clear message instead of stale data.
 */
@Service
public class TripAccessService {

    public static final String TRIP_DELETED = "TRIP_DELETED";

    private final TripRepository tripRepository;
    private final TripMemberRepository memberRepository;

    public TripAccessService(TripRepository tripRepository, TripMemberRepository memberRepository) {
        this.tripRepository = tripRepository;
        this.memberRepository = memberRepository;
    }

    public static StayApiException deleted() {
        return new StayApiException(HttpStatus.GONE, TRIP_DELETED, "This trip was deleted by its owner");
    }

    /** 404 for an unknown trip, 410 for a deleted one. */
    public Trip requireActive(UUID tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found"));
        if (trip.isDeleted()) throw deleted();
        return trip;
    }

    /** 401 when unauthenticated, 404 for an unknown trip, 410 for a deleted one, 403 for a non-member. */
    public Trip requireMember(UUID tripId, User user) {
        if (user == null) {
            throw new StayApiException(HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED", "Please log in to continue");
        }
        Trip trip = requireActive(tripId);
        if (!memberRepository.existsByTripIdAndUserId(tripId, user.getId())) {
            throw new StayApiException(HttpStatus.FORBIDDEN, "NOT_A_TRIP_MEMBER", "You are not a member of this trip");
        }
        return trip;
    }

    /** As {@link #requireMember}, and 403 TRIP_OWNER_ONLY unless the user created the trip. */
    public Trip requireOwner(UUID tripId, User user) {
        Trip trip = requireMember(tripId, user);
        if (!user.getId().equals(trip.getCreatedByUserId())) {
            throw new StayApiException(HttpStatus.FORBIDDEN, "TRIP_OWNER_ONLY", "Only the trip's creator can do this");
        }
        return trip;
    }
}
