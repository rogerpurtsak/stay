package com.stay.trips;

import com.stay.analytics.AnalyticsEvent;
import com.stay.analytics.AnalyticsLogger;
import com.stay.common.ResourceNotFoundException;
import com.stay.provider.StayProviderProperties;
import com.stay.stays.StayResponse;
import com.stay.stays.StayViewService;
import com.stay.tripmembers.MemberResponse;
import com.stay.tripmembers.TripMember;
import com.stay.tripmembers.TripMemberRepository;
import com.stay.swipes.Swipe;
import com.stay.swipes.SwipeRepository;
import com.stay.users.User;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.stay.analytics.AnalyticsLogger.fields;

@Service
public class TripService {

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final SwipeRepository swipeRepository;
    private final StayViewService stayView;
    private final TripValidator tripValidator;
    private final TripAccessService access;
    private final AnalyticsLogger analytics;
    private final StayProviderProperties providerProperties;

    public TripService(TripRepository tripRepository,
                       TripMemberRepository tripMemberRepository,
                       SwipeRepository swipeRepository,
                       StayViewService stayView,
                       TripValidator tripValidator,
                       TripAccessService access,
                       AnalyticsLogger analytics,
                       StayProviderProperties providerProperties) {
        this.tripRepository = tripRepository;
        this.tripMemberRepository = tripMemberRepository;
        this.swipeRepository = swipeRepository;
        this.stayView = stayView;
        this.tripValidator = tripValidator;
        this.access = access;
        this.analytics = analytics;
        this.providerProperties = providerProperties;
    }

    public Trip getById(UUID id) {
        return tripRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found"));
    }

    public Trip getByInviteCode(String inviteCode) {
        return tripRepository.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found"));
    }

    public String generateInviteCode() {
        String code;
        do {
            code = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
        } while (tripRepository.findByInviteCode(code).isPresent());
        return code;
    }

    @Transactional
    public CreateTripResponse createTrip(User user, CreateTripRequest request) {
        tripValidator.validate(request);
        String inviteCode = generateInviteCode();
        Trip trip = new Trip();
        trip.setLocationName(request.locationName());
        trip.setLatitude(request.latitude());
        trip.setLongitude(request.longitude());
        trip.setRadiusKm(request.radiusKm());
        trip.setGuests(request.guests());
        trip.setVibe(request.vibe());
        trip.setStartDate(request.startDate());
        trip.setEndDate(request.endDate());
        trip.setInviteCode(inviteCode);
        trip.setCreatedByUserId(user.getId());

        Trip saved = tripRepository.save(trip);

        TripMember member = new TripMember();
        member.setTripId(saved.getId());
        member.setUserId(user.getId());
        member.setDisplayName(user.getDisplayName());
        tripMemberRepository.save(member);

        // written after commit; the destination name is deliberately not logged
        analytics.emit(AnalyticsEvent.TRIP_CREATED, fields(
                "tripId", saved.getId(), "userId", user.getId(),
                "guests", saved.getGuests(), "radiusKm", saved.getRadiusKm(),
                "nights", ChronoUnit.DAYS.between(saved.getStartDate(), saved.getEndDate()),
                "hasCoordinates", saved.getLatitude() != null && saved.getLongitude() != null,
                "providerMode", providerProperties.mode()));

        return new CreateTripResponse(saved.getId(), saved.getInviteCode());
    }

    @Transactional
    public JoinTripResponse joinTrip(String inviteCode, JoinTripRequest request, User currentUser) {
        Trip trip = tripRepository.findByInviteCode(inviteCode)
                .orElseThrow(() -> new ResourceNotFoundException("Trip not found"));

        if (currentUser != null && tripMemberRepository.existsByTripIdAndUserId(trip.getId(), currentUser.getId())) {
            return new JoinTripResponse(trip.getId(), trip.getInviteCode(), trip.getLocationName());
        }

        TripMember member = new TripMember();
        member.setTripId(trip.getId());

        if (currentUser != null) {
            member.setUserId(currentUser.getId());
            member.setDisplayName(currentUser.getDisplayName());
        } else {
            if (request.guestToken() == null || request.guestToken().isBlank()) {
                throw new IllegalArgumentException("Guest token is required");
            }
            if (tripMemberRepository.existsByTripIdAndGuestToken(trip.getId(), request.guestToken())) {
                return new JoinTripResponse(trip.getId(), trip.getInviteCode(), trip.getLocationName());
            }
            member.setGuestToken(request.guestToken());
            member.setDisplayName(request.displayName());
        }

        tripMemberRepository.save(member);

        // Only a newly added member: re-joining (returned above) is not a friend joining
        analytics.emit(AnalyticsEvent.FRIEND_JOINED, fields(
                "tripId", trip.getId(),
                "userId", currentUser != null ? currentUser.getId() : null,
                "guest", currentUser == null,
                "memberCount", tripMemberRepository.findByTripId(trip.getId()).size()));

        return new JoinTripResponse(trip.getId(), trip.getInviteCode(), trip.getLocationName());
    }

    public TripDetailResponse getTripDetail(UUID tripId) {
        Trip trip = getById(tripId);
        List<MemberResponse> members = tripMemberRepository.findByTripId(tripId)
                .stream().map(MemberResponse::from).toList();
        return new TripDetailResponse(
                trip.getId(), trip.getInviteCode(), trip.getLocationName(),
                trip.getGuests(), trip.getStartDate(), trip.getEndDate(), members);
    }

    public List<UserTripResponse> getTripsForUser(UUID userId) {
        return tripMemberRepository.findByUserId(userId).stream()
                .map(member -> tripRepository.findById(member.getTripId()).map(trip -> {
                    int memberCount = tripMemberRepository.findByTripId(trip.getId()).size();
                    boolean isCreator = userId.equals(trip.getCreatedByUserId());
                    return new UserTripResponse(trip.getId(), trip.getInviteCode(),
                            trip.getLocationName(), trip.getStartDate(), trip.getEndDate(),
                            trip.getGuests(), isCreator, memberCount);
                }).orElse(null))
                .filter(Objects::nonNull)
                .toList();
    }

    public List<MemberResponse> getMembers(UUID tripId) {
        return tripMemberRepository.findByTripId(tripId)
                .stream().map(MemberResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<MemberLikedResponse> getMemberLiked(UUID tripId, User viewer) {
        Trip trip = access.requireMember(tripId, viewer);
        List<TripMember> members = tripMemberRepository.findByTripId(tripId);

        List<Swipe> allLikes = swipeRepository.findByTripIdAndLikedTrue(tripId);

        List<UUID> stayIds = allLikes.stream().map(Swipe::getStayId).distinct().toList();
        Map<UUID, StayResponse> stayMap = stayView.forIds(trip, stayIds).stream()
                .collect(Collectors.toMap(StayResponse::id, s -> s));

        Map<UUID, List<UUID>> likesByUser = allLikes.stream()
                .collect(Collectors.groupingBy(Swipe::getUserId,
                        Collectors.mapping(Swipe::getStayId, Collectors.toList())));

        return members.stream().map(member -> {
            List<StayResponse> liked = member.getUserId() == null
                    ? List.of()
                    : likesByUser.getOrDefault(member.getUserId(), List.of()).stream()
                            .map(stayMap::get)
                            .filter(Objects::nonNull)
                            .toList();
            return new MemberLikedResponse(member.getId(), member.getDisplayName(),
                    member.getUserId() == null, liked);
        }).toList();
    }
}
