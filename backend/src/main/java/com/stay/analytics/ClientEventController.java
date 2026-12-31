package com.stay.analytics;

import com.stay.common.StayApiException;
import com.stay.stays.CandidateStore;
import com.stay.trips.TripAccessService;
import com.stay.users.User;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

import static com.stay.analytics.AnalyticsLogger.fields;

/**
 * The one analytics event the server cannot observe itself: a member tapping a stay's booking link.
 *
 * Only an allow-listed event type is accepted, only from a trip member, only for a stay in that trip's deck and
 * only if that stay really has a booking link. Sandbox (LiteAPI) properties are never bookable, so a
 * {@code booking_button_clicked} for one is rejected and nothing is logged: no fake booking signal.
 */
@RestController
@RequestMapping("/api/trips/{tripId}/events")
public class ClientEventController {

    public record ClientEventRequest(String type, UUID stayId) {}

    private final TripAccessService access;
    private final CandidateStore candidates;
    private final JdbcClient jdbc;
    private final AnalyticsLogger analytics;

    public ClientEventController(TripAccessService access, CandidateStore candidates, JdbcClient jdbc,
                                 AnalyticsLogger analytics) {
        this.access = access;
        this.candidates = candidates;
        this.jdbc = jdbc;
        this.analytics = analytics;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void record(@PathVariable UUID tripId, @AuthenticationPrincipal User user,
                       @RequestBody ClientEventRequest request) {
        access.requireMember(tripId, user);
        AnalyticsEvent event = request == null ? null : AnalyticsEvent.clientReportable(request.type());
        if (event == null) {
            throw new StayApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_EVENT", "Unsupported event type");
        }
        if (request.stayId() == null || !candidates.isCandidate(tripId, request.stayId())) {
            throw new StayApiException(HttpStatus.NOT_FOUND, "STAY_NOT_IN_TRIP", "This stay is not part of the trip");
        }
        // mirrors StayResponse.bookingAvailable: only mock/demo stays with a link are bookable
        boolean bookable = jdbc.sql("SELECT source = 'MOCK' AND booking_url IS NOT NULL AND booking_url <> '' FROM stays WHERE id = :id")
                .param("id", request.stayId()).query(Boolean.class).optional().orElse(false);
        if (!bookable) {
            throw new StayApiException(HttpStatus.UNPROCESSABLE_ENTITY, "BOOKING_NOT_AVAILABLE",
                    "Booking is not available for this stay");
        }
        analytics.emit(event, fields("tripId", tripId, "userId", user.getId(), "stayId", request.stayId(), "source", "MOCK"));
    }
}
