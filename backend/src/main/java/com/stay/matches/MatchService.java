package com.stay.matches;

import com.stay.stays.StayResponse;
import com.stay.stays.StayViewService;
import com.stay.swipes.Swipe;
import com.stay.swipes.SwipeRepository;
import com.stay.tripmembers.TripMemberRepository;
import com.stay.trips.Trip;
import com.stay.trips.TripAccessService;
import com.stay.users.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class MatchService {

    /** A stay is a match once at least this many members liked it (shared with {@link MatchTracker}). */
    public static final int MIN_LIKES_FOR_MATCH = 2;

    private final SwipeRepository swipeRepository;
    private final StayViewService stayView;
    private final TripMemberRepository tripMemberRepository;
    private final TripAccessService access;

    public MatchService(SwipeRepository swipeRepository,
                        StayViewService stayView,
                        TripMemberRepository tripMemberRepository,
                        TripAccessService access) {
        this.swipeRepository = swipeRepository;
        this.stayView = stayView;
        this.tripMemberRepository = tripMemberRepository;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<MatchResponse> getMatches(UUID tripId, User user) {
        Trip trip = access.requireMember(tripId, user);
        int memberCount = tripMemberRepository.findByTripId(tripId).size();
        List<Swipe> likes = swipeRepository.findByTripIdAndLikedTrue(tripId);

        Map<UUID, Long> likeCountByStay = likes.stream()
                .collect(Collectors.groupingBy(Swipe::getStayId, Collectors.counting()));

        List<Map.Entry<UUID, Long>> matched = likeCountByStay.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_LIKES_FOR_MATCH)
                .sorted(Map.Entry.<UUID, Long>comparingByValue().reversed()
                        .thenComparing(Map.Entry::getKey))
                .toList();

        Map<UUID, StayResponse> stays = stayView.forIds(trip, matched.stream().map(Map.Entry::getKey).toList())
                .stream().collect(Collectors.toMap(StayResponse::id, s -> s));

        return matched.stream().map(e -> {
            StayResponse stay = stays.get(e.getKey());
            if (stay == null) return null;
            int likedCount = e.getValue().intValue();
            int pct = memberCount > 0 ? (int) Math.round(likedCount * 100.0 / memberCount) : 0;
            return new MatchResponse(stay, likedCount, memberCount, pct, likedCount >= memberCount);
        }).filter(Objects::nonNull).toList();
    }
}
