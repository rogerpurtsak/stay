package com.stay.trips;

import com.stay.common.StayApiException;
import com.stay.tripmembers.TripMemberRepository;
import com.stay.users.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Authenticated trip-membership checks shared by deck, detail, refresh, swipe, liked and match routes. */
@Service
public class TripAccessService {

    private final TripRepository tripRepository;
    private final TripMemberRepository memberRepository;

    public TripAccessService(TripRepository tripRepository, TripMemberRepository memberRepository) {
        this.tripRepository = tripRepository;
        this.memberRepository = memberRepository;
    }

    /** 401 when unauthenticated, 404 for an unknown trip, 403 for a non-member. */
    public Trip requireMember(UUID tripId, User user) {
        if (user == null) {
            throw new StayApiException(HttpStatus.UNAUTHORIZED, "AUTH_REQUIRED", "Please log in to continue");
        }
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new com.stay.common.ResourceNotFoundException("Trip not found"));
        if (!memberRepository.existsByTripIdAndUserId(tripId, user.getId())) {
            throw new StayApiException(HttpStatus.FORBIDDEN, "NOT_A_TRIP_MEMBER", "You are not a member of this trip");
        }
        return trip;
    }
}
