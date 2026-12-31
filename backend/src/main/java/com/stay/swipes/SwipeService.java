package com.stay.swipes;

import com.stay.analytics.AnalyticsEvent;
import com.stay.analytics.AnalyticsLogger;
import com.stay.common.StayApiException;
import com.stay.matches.MatchTracker;
import com.stay.stays.CandidateStore;
import com.stay.stays.StayResponse;
import com.stay.stays.StayViewService;
import com.stay.trips.Trip;
import com.stay.trips.TripAccessService;
import com.stay.users.User;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static com.stay.analytics.AnalyticsLogger.fields;

@Service
public class SwipeService {

    private final SwipeRepository swipeRepository;
    private final StayViewService stayView;
    private final TripAccessService access;
    private final CandidateStore candidates;
    private final MatchTracker matchTracker;
    private final AnalyticsLogger analytics;

    public SwipeService(SwipeRepository swipeRepository, StayViewService stayView,
                        TripAccessService access, CandidateStore candidates,
                        MatchTracker matchTracker, AnalyticsLogger analytics) {
        this.swipeRepository = swipeRepository;
        this.stayView = stayView;
        this.access = access;
        this.candidates = candidates;
        this.matchTracker = matchTracker;
        this.analytics = analytics;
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

        // Only a newly recorded vote produces events; duplicates returned above produce none.
        UUID stayId = request.stayId();
        String source = candidates.findRef(stayId).map(CandidateStore.StayRef::source).orElse(null);
        analytics.emit(AnalyticsEvent.SWIPE_MADE, fields(
                "tripId", tripId, "userId", userId, "stayId", stayId, "liked", request.liked(), "source", source));
        if (request.liked()) {
            analytics.emit(AnalyticsEvent.LIKE_MADE, fields(
                    "tripId", tripId, "userId", userId, "stayId", stayId, "source", source));
            matchTracker.onLikeCommitted(tripId, stayId, userId, source);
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
