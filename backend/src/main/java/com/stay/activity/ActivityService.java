package com.stay.activity;

import com.stay.addeditems.AddedItemRepository;
import com.stay.stays.Stay;
import com.stay.stays.StayRepository;
import com.stay.swipes.Swipe;
import com.stay.swipes.SwipeRepository;
import com.stay.tripmembers.TripMember;
import com.stay.tripmembers.TripMemberRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ActivityService {

    private final SwipeRepository swipeRepository;
    private final StayRepository stayRepository;
    private final TripMemberRepository tripMemberRepository;
    private final AddedItemRepository addedItemRepository;
    private final org.springframework.jdbc.core.simple.JdbcClient jdbc;

    public ActivityService(SwipeRepository swipeRepository,
                           StayRepository stayRepository,
                           TripMemberRepository tripMemberRepository,
                           AddedItemRepository addedItemRepository,
                           org.springframework.jdbc.core.simple.JdbcClient jdbc) {
        this.swipeRepository = swipeRepository;
        this.stayRepository = stayRepository;
        this.tripMemberRepository = tripMemberRepository;
        this.addedItemRepository = addedItemRepository;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<ActivityEvent> getActivity(UUID tripId) {
        List<ActivityEvent> events = new ArrayList<>();

        Map<UUID, String> memberNames = tripMemberRepository.findByTripId(tripId).stream()
                .filter(m -> m.getUserId() != null)
                .collect(Collectors.toMap(TripMember::getUserId, TripMember::getDisplayName, (a, b) -> a));

        // JOIN events
        tripMemberRepository.findByTripId(tripId).forEach(member ->
                events.add(new ActivityEvent("JOIN", member.getDisplayName(),
                        member.getDisplayName() + " joined the trip", member.getJoinedAt())));

        // Batch load all stays referenced by likes
        List<Swipe> likes = swipeRepository.findByTripIdAndLikedTrue(tripId);
        Set<UUID> stayIds = likes.stream().map(Swipe::getStayId).collect(Collectors.toSet());
        Map<UUID, String> stayNames = stayIds.isEmpty() ? Map.of() :
                stayRepository.findAllById(stayIds).stream()
                        .collect(Collectors.toMap(Stay::getId, Stay::getName));

        // LIKE events
        likes.forEach(swipe -> {
            String name = memberNames.getOrDefault(swipe.getUserId(), "Someone");
            String stayName = stayNames.get(swipe.getStayId());
            if (stayName != null) {
                events.add(new ActivityEvent("LIKE", name, name + " liked " + stayName, swipe.getSwipedAt()));
            }
        });

        // MATCH events — 2nd like timestamp marks when the match was created
        likes.stream()
                .collect(Collectors.groupingBy(Swipe::getStayId))
                .entrySet().stream()
                .filter(e -> e.getValue().size() >= 2)
                .forEach(e -> {
                    String stayName = stayNames.get(e.getKey());
                    if (stayName == null) return;
                    Instant matchAt = e.getValue().stream()
                            .map(Swipe::getSwipedAt)
                            .sorted()
                            .skip(1)
                            .findFirst()
                            .orElse(Instant.now());
                    events.add(new ActivityEvent("MATCH", null, "New match: " + stayName, matchAt));
                });

        // ADDED_ITEM events
        addedItemRepository.findByTripIdOrderByCreatedAtDesc(tripId).forEach(item ->
                events.add(new ActivityEvent("ADDED_ITEM", item.getAddedByDisplayName(),
                        item.getAddedByDisplayName() + " added “" + item.getTitle() + "”",
                        item.getCreatedAt())));

        // TRIP_UPDATED / FILTERS_CHANGED: edits and filter changes (#57)
        jdbc.sql("SELECT kind, actor_name, description, created_at FROM trip_changes WHERE trip_id = :t")
                .param("t", tripId)
                .query((rs, n) -> new ActivityEvent(rs.getString("kind"), rs.getString("actor_name"),
                        rs.getString("description"), rs.getTimestamp("created_at").toInstant()))
                .list()
                .forEach(events::add);

        events.sort(Comparator.comparing(ActivityEvent::occurredAt).reversed());
        return events;
    }
}
