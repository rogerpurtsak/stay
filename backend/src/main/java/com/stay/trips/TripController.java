package com.stay.trips;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import com.stay.users.User;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    private final TripService tripService;
    private final TripManagementService management;

    public TripController(TripService tripService, TripManagementService management) {
        this.tripService = tripService;
        this.management = management;
    }

    @GetMapping("/{id}")
    public TripDetailResponse getTrip(@PathVariable UUID id, @AuthenticationPrincipal User user) {
        return tripService.getTripDetail(id, user);
    }

    /** Owner only. Changing dates, destination or guests resets the group's votes; see {@link TripManagementService}. */
    @PatchMapping("/{id}")
    public TripUpdateResponse updateTrip(@PathVariable UUID id, @AuthenticationPrincipal User user,
                                         @RequestBody UpdateTripRequest request) {
        TripManagementService.UpdateResult r = management.update(id, user, request);
        return new TripUpdateResponse(tripService.getTripDetail(id, user), r.changedFields(), r.votesReset(), r.removedStays());
    }

    /** Owner only. Soft delete: the trip disappears for every member and its invite answers 410. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTrip(@PathVariable UUID id, @AuthenticationPrincipal User user) {
        management.delete(id, user);
    }

    /** Any member: the shared deck filters (budget per night, minimum stars, order). */
    @PutMapping("/{id}/filters")
    public TripFilters setFilters(@PathVariable UUID id, @AuthenticationPrincipal User user,
                                  @RequestBody TripFiltersRequest request) {
        return management.setFilters(id, user, request);
    }

    @GetMapping("/join/{inviteCode}")
    public Trip getTripByInviteCode(@PathVariable String inviteCode) {
        return tripService.getByInviteCode(inviteCode);
    }

    @GetMapping("/{tripId}/member-liked")
    public List<MemberLikedResponse> getMemberLiked(@PathVariable UUID tripId, @AuthenticationPrincipal User user) {
        return tripService.getMemberLiked(tripId, user);
    }

    @PostMapping
    public CreateTripResponse createTrip(@AuthenticationPrincipal User user, @Valid @RequestBody CreateTripRequest request) {
        return tripService.createTrip(user, request);
    }

    @PostMapping("/{inviteCode}/join")
    public JoinTripResponse joinTrip(
            @PathVariable String inviteCode,
            @RequestBody JoinTripRequest request,
            @AuthenticationPrincipal User currentUser) {
        return tripService.joinTrip(inviteCode, request, currentUser);
    }
}
