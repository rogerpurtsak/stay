package com.stay.swipes;

import com.stay.common.StayApiException;
import com.stay.stays.CandidateStore;
import com.stay.stays.StayResponse;
import com.stay.stays.StayViewService;
import com.stay.trips.Trip;
import com.stay.trips.TripAccessService;
import com.stay.users.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class SwipeService {

    private static final Logger log = LoggerFactory.getLogger(SwipeService.class);

    private final SwipeRepository swipeRepository;
    private final StayViewService stayView;
    private final TripAccessService access;
    private final CandidateStore candidates;

    public SwipeService(SwipeRepository swipeRepository, StayViewService stayView,
                        TripAccessService access, CandidateStore candidates) {
        this.swipeRepository = swipeRepository;
        this.stayView = stayView;
        this.access = access;
        this.candidates = candidates;
    }

    /** Idempotent: a repeated vote (including a concurrent duplicate) is accepted without a second record. */
    public void createSwipe(UUID tripId, User user, SwipeRequest request) {
        access.requireMember(tripId, user);
        if (request.stayId() == null) {
            throw new IllegalArgumentException("stayId is required");
        }
        if (!candidates.isCandidate(tripId, request.stayId())) {
            throw new StayApiException(HttpStatus.NOT_FOUND, "STAY_NOT_IN_TRIP", "This stay is not part of the trip");
        }
        UUID userId = user.getId();
        if (swipeRepository.existsByTripIdAndUserIdAndStayId(tripId, userId, request.stayId())) {
            return;
        }
        Swipe swipe = new Swipe();
        swipe.setTripId(tripId);
        swipe.setUserId(userId);
        swipe.setStayId(request.stayId());
        swipe.setLiked(request.liked());
        try {
            swipeRepository.saveAndFlush(swipe);
        } catch (DataIntegrityViolationException e) {
            return; // lost a race with an identical vote: the unique constraint kept it to one record
        }

        if (request.liked()) {
            log.info("event=like_made tripId={} userId={} stayId={}", tripId, userId, request.stayId());
        } else {
            log.info("event=swipe_made liked=false tripId={} userId={} stayId={}", tripId, userId, request.stayId());
        }
    }

    @Transactional(readOnly = true)
    public List<StayResponse> getLikedStays(UUID tripId, User user) {
        Trip trip = access.requireMember(tripId, user);
        List<UUID> ids = swipeRepository.findByTripIdAndUserIdAndLikedTrue(tripId, user.getId()).stream()
                .map(Swipe::getStayId).toList();
        return stayView.forIds(trip, ids);
    }

    public void unlike(UUID tripId, User user, UUID stayId) {
        access.requireMember(tripId, user);
        swipeRepository.findByTripIdAndUserIdAndStayId(tripId, user.getId(), stayId)
                .ifPresent(swipeRepository::delete);
    }
}
