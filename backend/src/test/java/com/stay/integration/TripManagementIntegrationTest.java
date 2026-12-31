package com.stay.integration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.stay.analytics.AnalyticsLogger;
import com.stay.trips.TripPurgeJob;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Issue #57 in mock mode: edit (owner), filters (any member), soft delete + purge. */
@SpringBootTest
@AutoConfigureMockMvc
class TripManagementIntegrationTest extends IntegrationTestBase {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        SharedPostgresProps.register(r);
        r.add("stay.provider.mode", () -> "mock");
        r.add("stay.scheduling.enabled", () -> "false");
    }

    @Autowired TripPurgeJob purgeJob;

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger analyticsLogger = (Logger) LoggerFactory.getLogger(AnalyticsLogger.LOGGER_NAME);

    @BeforeEach
    void capture() { appender.start(); analyticsLogger.addAppender(appender); }

    @AfterEach
    void release() { analyticsLogger.detachAppender(appender); }

    private List<JsonNode> events(Trip trip, String type) throws Exception {
        List<JsonNode> out = new ArrayList<>();
        for (ILoggingEvent e : List.copyOf(appender.list)) {
            JsonNode n = JSON.readTree(e.getFormattedMessage());
            if (n.get("event").asText().equals(type) && n.path("tripId").asText().equals(trip.id().toString())) out.add(n);
        }
        return out;
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder b, Account a, Object body) throws Exception {
        if (body != null) b = b.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        return mvc.perform(auth(b, a)).andReturn().getResponse();
    }

    private JsonNode body(MockHttpServletResponse r) throws Exception {
        return JSON.readTree(r.getContentAsString());
    }

    private JsonNode deck(Account a, Trip t) throws Exception {
        return getJson(a, "/api/trips/" + t.id() + "/stays");
    }

    // ---- edit --------------------------------------------------------------------------------------

    @Test
    void onlyTheOwnerCanEditOrDeleteAndTheDetailSaysWhoIsOwner() throws Exception {
        Account owner = register();
        Account member = register();
        Account outsider = register();
        Trip trip = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        join(member, trip);
        String path = "/api/trips/" + trip.id();
        Map<String, Object> edit = Map.of("guests", 3);

        assertThat(send(patch(path), member, edit).getStatus()).isEqualTo(403);
        assertThat(body(send(patch(path), member, edit)).get("code").asText()).isEqualTo("TRIP_OWNER_ONLY");
        assertThat(send(patch(path), outsider, edit).getStatus()).isEqualTo(403);
        assertThat(send(patch(path), null, edit).getStatus()).isEqualTo(401);
        assertThat(send(delete(path), member, null).getStatus()).isEqualTo(403);

        assertThat(getJson(owner, path).get("viewerIsOwner").asBoolean()).isTrue();
        assertThat(getJson(member, path).get("viewerIsOwner").asBoolean()).isFalse();
        assertThat(getJson(null, path).get("viewerIsOwner").asBoolean()).isFalse();
        JsonNode detail = getJson(owner, path);
        assertThat(detail.get("radiusKm").asInt()).isEqualTo(10);
        assertThat(detail.get("latitude").decimalValue()).isEqualByComparingTo("28.092");
        assertThat(detail.get("filters").get("sort").asText()).isEqualTo("RECOMMENDED");
        assertThat(detail.get("filters").get("currency").asText()).isEqualTo("EUR");
        assertThat(detail.get("filters").get("minPricePerPerson").isNull()).isTrue();
        assertThat(detail.get("filters").get("maxPricePerPerson").isNull()).isTrue();
    }

    @Test
    void changingTheDatesResetsEveryVoteAndMatchAndANewMatchIsAnnouncedAgain() throws Exception {
        Account a = register();
        Account b = register();
        Trip trip = createTrip(a, tripBody(inDays(30), inDays(33), 2));
        join(b, trip);
        JsonNode before = deck(a, trip);
        String stay = before.get(0).get("id").asText();
        swipe(a, trip, stay, true);
        swipe(b, trip, stay, true);
        swipe(a, trip, before.get(1).get("id").asText(), false);
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/matches")).hasSize(1);
        assertThat(events(trip, "match_created")).hasSize(1);

        var res = send(patch("/api/trips/" + trip.id()), a, Map.of("startDate", inDays(40), "endDate", inDays(45)));
        assertThat(res.getStatus()).isEqualTo(200);
        JsonNode r = body(res);
        assertThat(r.get("votesReset").asBoolean()).isTrue();
        assertThat(r.get("changed").toString()).isEqualTo("[\"dates\"]");
        assertThat(r.get("trip").get("startDate").asText()).isEqualTo(inDays(40));

        assertThat(getJson(a, "/api/trips/" + trip.id() + "/matches")).isEmpty();
        assertThat(getJson(b, "/api/trips/" + trip.id() + "/liked")).isEmpty();
        JsonNode after = deck(a, trip);
        assertThat(after.size()).isEqualTo(before.size());                       // nothing swiped any more
        assertThat(after.get(0).get("nights").asInt()).isEqualTo(5);             // re-quoted for the new dates
        assertThat(jdbc.sql("SELECT COUNT(*) FROM trip_matches WHERE trip_id = :t").param("t", trip.id()).query(Integer.class).single()).isZero();

        swipe(a, trip, stay, true);
        swipe(b, trip, stay, true);
        assertThat(events(trip, "match_created")).hasSize(2);                    // a new match after the reset

        JsonNode updated = events(trip, "trip_updated").get(0);
        assertThat(updated.get("changed").asText()).isEqualTo("dates");
        assertThat(updated.get("votesReset").asBoolean()).isTrue();
        JsonNode activity = getJson(a, "/api/trips/" + trip.id() + "/activity");
        assertThat(activity.toString()).contains("changed the dates. Everyone's votes were reset.");
    }

    @Test
    void guestsAndDestinationAlsoResetButAnUnchangedEditDoesNothing() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(30), inDays(33), 2));
        String stay = deck(a, trip).get(0).get("id").asText();
        swipe(a, trip, stay, true);

        JsonNode same = body(send(patch("/api/trips/" + trip.id()), a, Map.of("guests", 2, "radiusKm", 10)));
        assertThat(same.get("changed")).isEmpty();
        assertThat(same.get("votesReset").asBoolean()).isFalse();
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/liked")).hasSize(1);
        assertThat(events(trip, "trip_updated")).isEmpty();

        assertThat(body(send(patch("/api/trips/" + trip.id()), a, Map.of("guests", 4))).get("votesReset").asBoolean()).isTrue();
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/liked")).isEmpty();

        swipe(a, trip, stay, true);
        JsonNode moved = body(send(patch("/api/trips/" + trip.id()), a,
                Map.of("locationName", "Tallinn, Estonia", "latitude", 59.437, "longitude", 24.7536)));
        assertThat(moved.get("changed").toString()).isEqualTo("[\"destination\"]");
        assertThat(moved.get("votesReset").asBoolean()).isTrue();
        assertThat(moved.get("trip").get("locationName").asText()).isEqualTo("Tallinn, Estonia");
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/liked")).isEmpty();
    }

    @Test
    void radiusOnlyKeepsVotesInMockMode() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(30), inDays(33), 2));
        String stay = deck(a, trip).get(0).get("id").asText();
        swipe(a, trip, stay, true);
        JsonNode r = body(send(patch("/api/trips/" + trip.id()), a, Map.of("radiusKm", 50)));
        assertThat(r.get("votesReset").asBoolean()).isFalse();
        assertThat(r.get("removedStays").asInt()).isZero();
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/liked")).hasSize(1);
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/activity").toString())
                .contains("changed the search radius to 50 km.");
    }

    @Test
    void editsAreValidatedLikeANewTrip() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(30), inDays(33), 2));
        String path = "/api/trips/" + trip.id();
        assertThat(send(patch(path), a, Map.of("startDate", inDays(-5))).getStatus()).isEqualTo(400);
        assertThat(send(patch(path), a, Map.of("endDate", inDays(30))).getStatus()).isEqualTo(400);    // end must be after start
        assertThat(send(patch(path), a, Map.of("guests", 11)).getStatus()).isEqualTo(400);
        assertThat(send(patch(path), a, Map.of("guests", 0)).getStatus()).isEqualTo(400);
        assertThat(send(patch(path), a, Map.of("radiusKm", 500)).getStatus()).isEqualTo(400);
        assertThat(send(patch(path), a, Map.of("latitude", 1.0, "longitude", 2.0)).getStatus()).isEqualTo(400);  // coords without a place
        assertThat(send(patch(path), a, Map.of("locationName", "  ")).getStatus()).isEqualTo(400);
        assertThat(getJson(a, path).get("guests").asInt()).isEqualTo(2);                                // nothing applied
        assertThat(events(trip, "trip_updated")).isEmpty();
    }

    // ---- filters -----------------------------------------------------------------------------------

    @Test
    void anyMemberCanSetSharedFiltersThatShapeTheDeckButNotLikes() throws Exception {
        Account owner = register();
        Account member = register();
        Trip trip = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        join(member, trip);
        JsonNode full = deck(member, trip);
        String liked = null;
        for (JsonNode s : full) if (s.get("pricePerPersonNight").decimalValue().compareTo(BigDecimal.valueOf(50)) > 0) { liked = s.get("id").asText(); break; }
        assertThat(liked).as("seed data has a stay above the budget").isNotNull();
        swipe(member, trip, liked, true);

        var res = send(put("/api/trips/" + trip.id() + "/filters"), member,
                Map.of("minPricePerPerson", 20, "maxPricePerPerson", 50, "minStars", 4, "sort", "PRICE_ASC"));
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(body(res).get("maxPricePerPerson").decimalValue()).isEqualByComparingTo("50");
        assertThat(body(res).get("minPricePerPerson").decimalValue()).isEqualByComparingTo("20");
        assertThat(getJson(owner, "/api/trips/" + trip.id()).get("filters").get("minStars").asInt()).isEqualTo(4);

        var deckRes = mvc.perform(auth(get("/api/trips/" + trip.id() + "/stays"), owner)).andReturn().getResponse();
        JsonNode filtered = body(deckRes);
        int hidden = Integer.parseInt(deckRes.getHeader("X-Deck-Hidden-By-Filters"));
        assertThat(filtered.size() + hidden).isEqualTo(full.size());               // owner has not swiped anything
        assertThat(filtered.size()).isPositive();
        BigDecimal previous = BigDecimal.ZERO;
        for (JsonNode s : filtered) {
            assertThat(s.get("pricePerPersonNight").decimalValue()).isBetween(BigDecimal.valueOf(20), BigDecimal.valueOf(50));
            // 2 guests: per person per night is the whole stay / nights / 2
            assertThat(s.get("pricePerPersonNight").decimalValue()).isEqualByComparingTo(
                    s.get("priceTotal").decimalValue().divide(BigDecimal.valueOf(6), 2, java.math.RoundingMode.HALF_UP));
            assertThat(s.get("starRating").asInt()).isGreaterThanOrEqualTo(4);
            assertThat(s.get("priceTotal").decimalValue()).isGreaterThanOrEqualTo(previous);   // cheapest first
            previous = s.get("priceTotal").decimalValue();
        }
        assertThat(getJson(member, "/api/trips/" + trip.id() + "/liked")).hasSize(1);      // likes are not filtered

        assertThat(getJson(owner, "/api/trips/" + trip.id() + "/activity").toString())
                .contains("changed the filters: €20–€50 per person/night · 4★+ · cheapest first");
        JsonNode e = events(trip, "trip_filters_changed").get(0);
        assertThat(e.get("minStars").asInt()).isEqualTo(4);
        assertThat(e.get("sort").asText()).isEqualTo("PRICE_ASC");

        // same filters again: no new change; clearing them restores the deck
        send(put("/api/trips/" + trip.id() + "/filters"), owner, Map.of("minPricePerPerson", 20.00, "maxPricePerPerson", 50.0, "minStars", 4, "sort", "price_asc"));
        assertThat(events(trip, "trip_filters_changed")).hasSize(1);
        send(put("/api/trips/" + trip.id() + "/filters"), owner, Map.of());
        var cleared = mvc.perform(auth(get("/api/trips/" + trip.id() + "/stays"), owner)).andReturn().getResponse();
        assertThat(body(cleared).size()).isEqualTo(full.size());
        assertThat(cleared.getHeader("X-Deck-Hidden-By-Filters")).isEqualTo("0");
        assertThat(getJson(owner, "/api/trips/" + trip.id() + "/activity").toString()).contains("cleared the filters");
    }

    @Test
    void filterValuesAreValidatedAndOutsidersCannotSetThem() throws Exception {
        Account a = register();
        Account outsider = register();
        Trip trip = createTrip(a, tripBody(inDays(30), inDays(33), 2));
        String path = "/api/trips/" + trip.id() + "/filters";
        assertThat(send(put(path), a, Map.of("maxPricePerPerson", 0)).getStatus()).isEqualTo(400);
        assertThat(send(put(path), a, Map.of("minPricePerPerson", -5)).getStatus()).isEqualTo(400);
        assertThat(send(put(path), a, Map.of("minPricePerPerson", 80, "maxPricePerPerson", 50)).getStatus()).isEqualTo(400);
        assertThat(send(put(path), a, Map.of("minStars", 6)).getStatus()).isEqualTo(400);
        assertThat(send(put(path), a, Map.of("sort", "RANDOM")).getStatus()).isEqualTo(400);
        assertThat(send(put(path), outsider, Map.of("minStars", 3)).getStatus()).isEqualTo(403);
        assertThat(send(put(path), null, Map.of("minStars", 3)).getStatus()).isEqualTo(401);
        assertThat(events(trip, "trip_filters_changed")).isEmpty();
    }

    // ---- delete ------------------------------------------------------------------------------------

    @Test
    void deletingATripRemovesItForEveryoneAndTheInviteSaysSo() throws Exception {
        Account owner = register();
        Account member = register();
        Trip trip = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        join(member, trip);
        String stay = deck(member, trip).get(0).get("id").asText();
        swipe(member, trip, stay, true);

        assertThat(send(delete("/api/trips/" + trip.id()), owner, null).getStatus()).isEqualTo(204);
        assertThat(events(trip, "trip_deleted").get(0).get("memberCount").asInt()).isEqualTo(2);

        for (Account who : List.of(owner, member)) {
            assertThat(getJson(who, "/api/users/me/trips").toString()).doesNotContain(trip.id().toString());
        }
        String base = "/api/trips/" + trip.id();
        for (String p : List.of(base, base + "/stays", base + "/member-liked", base + "/matches", base + "/liked",
                base + "/activity", base + "/items", base + "/members")) {
            var r = send(get(p), member, null);
            assertThat(r.getStatus()).as(p).isEqualTo(410);
            assertThat(body(r).get("code").asText()).as(p).isEqualTo("TRIP_DELETED");
        }
        assertThat(swipe(member, trip, stay, false)).isEqualTo(410);
        assertThat(send(put(base + "/filters"), member, Map.of("minStars", 3)).getStatus()).isEqualTo(410);
        assertThat(send(patch(base), owner, Map.of("guests", 3)).getStatus()).isEqualTo(410);
        assertThat(send(delete(base), owner, null).getStatus()).isEqualTo(410);

        Account newcomer = register();
        var join = send(post("/api/trips/" + trip.inviteCode() + "/join"), newcomer, Map.of());
        assertThat(join.getStatus()).isEqualTo(410);
        assertThat(body(join).get("message").asText()).isEqualTo("This trip was deleted by its owner");
        assertThat(send(get("/api/trips/join/" + trip.inviteCode()), null, null).getStatus()).isEqualTo(410);
    }

    @Test
    void deletedTripsArePurgedAfterTheRetentionPeriodOnly() throws Exception {
        Account owner = register();
        Trip old = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        Trip recent = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        Trip live = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        String stay = deck(owner, old).get(0).get("id").asText();
        swipe(owner, old, stay, true);
        send(delete("/api/trips/" + old.id()), owner, null);
        send(delete("/api/trips/" + recent.id()), owner, null);
        jdbc.sql("UPDATE trips SET deleted_at = now() - interval '31 days' WHERE id = :t").param("t", old.id()).update();

        assertThat(purgeJob.purge()).isGreaterThanOrEqualTo(1);

        assertThat(jdbc.sql("SELECT COUNT(*) FROM trips WHERE id = :t").param("t", old.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM swipes WHERE trip_id = :t").param("t", old.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT COUNT(*) FROM trip_members WHERE trip_id = :t").param("t", old.id()).query(Integer.class).single()).isZero();
        assertThat(send(get("/api/trips/join/" + old.inviteCode()), null, null).getStatus()).isEqualTo(404);
        assertThat(send(get("/api/trips/join/" + recent.inviteCode()), null, null).getStatus()).isEqualTo(410);   // still within 30 days
        assertThat(send(get("/api/trips/" + live.id()), owner, null).getStatus()).isEqualTo(200);
    }

    @Test
    void priceListIsPerPersonPerNightAscendingAndIgnoresFiltersAndSwipes() throws Exception {
        Account owner = register();
        Account member = register();
        Trip trip = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        join(member, trip);
        String path = "/api/trips/" + trip.id() + "/stays/prices";
        assertThat(send(get(path), register(), Map.of()).getStatus()).isEqualTo(403);

        JsonNode p = getJson(member, path);                         // works before anyone opened the deck
        assertThat(p.get("currency").asText()).isEqualTo("EUR");
        assertThat(p.get("guests").asInt()).isEqualTo(2);
        List<BigDecimal> prices = new java.util.ArrayList<>();
        p.get("prices").forEach(n -> prices.add(n.decimalValue()));
        JsonNode deck = deck(owner, trip);
        assertThat(prices).hasSize(deck.size()).isSorted();
        List<BigDecimal> fromDeck = new java.util.ArrayList<>();
        deck.forEach(s -> fromDeck.add(s.get("pricePerPersonNight").decimalValue()));
        assertThat(prices).containsExactlyInAnyOrderElementsOf(fromDeck);

        swipe(owner, trip, deck.get(0).get("id").asText(), false);
        send(put("/api/trips/" + trip.id() + "/filters"), owner, Map.of("maxPricePerPerson", 1));
        assertThat(getJson(member, path).get("prices")).hasSize(prices.size());
    }
}
