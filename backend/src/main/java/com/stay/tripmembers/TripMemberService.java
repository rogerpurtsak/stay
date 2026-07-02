package com.stay.tripmembers;

import com.stay.swipes.SwipeRepository;
import com.stay.trips.TripRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TripMemberService {

    private final TripMemberRepository tripMemberRepository;
    private final SwipeRepository swipeRepository;
    private final TripRepository tripRepository;

    public TripMemberService(TripMemberRepository tripMemberRepository,
                             SwipeRepository swipeRepository,
                             TripRepository tripRepository) {
        this.tripMemberRepository = tripMemberRepository;
        this.swipeRepository = swipeRepository;
        this.tripRepository = tripRepository;
    }

    public List<TripMember> getByTripId(UUID tripId) {
        return tripMemberRepository.findByTripId(tripId);
    }

    @Transactional
    public void leave(UUID tripId, UUID userId) {
        tripRepository.findById(tripId).ifPresent(trip -> {
            if (userId.equals(trip.getCreatedByUserId())) {
                throw new IllegalArgumentException("Trip creator cannot leave their own trip");
            }
        });
        swipeRepository.deleteByTripIdAndUserId(tripId, userId);
        tripMemberRepository.findByTripIdAndUserId(tripId, userId)
                .ifPresent(tripMemberRepository::delete);
    }
}
