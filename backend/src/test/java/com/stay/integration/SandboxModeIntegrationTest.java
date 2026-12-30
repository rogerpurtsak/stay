package com.stay.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.stay.stays.SearchCoordinator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full stack in liteapi-sandbox mode against real Postgres, with the real HTTP client talking to a loopback
 * stub (synthetic responses). Proves the application behaviour, NOT the real sandbox contract.
 */
@SpringBootTest
@AutoConfigureMockMvc
class SandboxModeIntegrationTest extends IntegrationTestBase {

    private static final LiteApiStubServer STUB = new LiteApiStubServer();
    private static final String DUMMY_KEY = "integration-dummy-key";

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        SharedPostgresProps.register(r);
        r.add("stay.provider.mode", () -> "liteapi-sandbox");
        r.add("liteapi.sandbox-key", () -> DUMMY_KEY);
        r.add("liteapi.base-url", STUB::baseUrl);
        r.add("stay.deck.min-refresh-interval-seconds", () -> "0");
    }

    @Autowired SearchCoordinator coordinator;

    @BeforeEach
    void reset() {
        STUB.reset();
        coordinator.clear();
        STUB.hotels = List.of(
                new LiteApiStubServer.Hotel("it-" + shortId() + "-a", "Alpha Hotel", 28.092, -16.736, 100),
                new LiteApiStubServer.Hotel("it-" + shortId() + "-b", "Bravo Hotel", 28.10, -16.74, 150),
                new LiteApiStubServer.Hotel("it-" + shortId() + "-c", "Charlie Hotel", 28.08, -16.72, 80));
    }

    private static String shortId() { return UUID.randomUUID().toString().substring(0, 8); }

    // ---- provider-backed deck ------------------------------------------------------------------------

    @Test
    void deckComesFromProviderWithTripScopedQuotesAndReachesProviderCorrectly() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(60), inDays(66), 4));

        MvcResult res = mvc.perform(auth(get("/api/trips/" + trip.id() + "/stays"), a)).andReturn();
        JsonNode deck = JSON.readTree(res.getResponse().getContentAsString());

        assertThat(res.getResponse().getHeader("X-Deck-Total")).isEqualTo("3");
        assertThat(deck).hasSize(3);
        JsonNode alpha = deck.get(0);
        assertThat(alpha.get("source").asText()).isEqualTo("LITEAPI_SANDBOX");
        assertThat(alpha.get("name").asText()).isEqualTo("Alpha Hotel");
        assertThat(alpha.get("currency").asText()).isEqualTo("EUR");
        assertThat(alpha.get("priceTotal").decimalValue()).isEqualByComparingTo("600.00");      // 100 x 6 nights
        assertThat(alpha.get("priceFrom").decimalValue()).isEqualByComparingTo("100.00");
        assertThat(alpha.get("nights").asInt()).isEqualTo(6);
        assertThat(alpha.get("quoteStatus").asText()).isEqualTo("CURRENT");
        assertThat(alpha.get("bookingAvailable").asBoolean()).isFalse();
        assertThat(alpha.get("bookingUrl").isNull()).isTrue();                                 // no invented deeplink
        assertThat(alpha.get("vibeTags")).isEmpty();                                           // no invented tags
        assertThat(alpha.get("imageUrls").get(0).asText()).startsWith("https://img.example/");
        assertThat(alpha.get("taxStatus").asText()).isEqualTo("UNKNOWN");

        // destination, dates, radius and whole party reached the provider
        JsonNode sent = STUB.rateBodies.get(0);
        assertThat(sent.get("checkin").asText()).isEqualTo(inDays(60));
        assertThat(sent.get("checkout").asText()).isEqualTo(inDays(66));
        assertThat(sent.get("occupancies").get(0).get("adults").asInt()).isEqualTo(4);
        assertThat(sent.get("radius").asInt()).isEqualTo(10_000);
        assertThat(sent.get("latitude").asDouble()).isEqualTo(28.092);
        assertThat(sent.get("longitude").asDouble()).isEqualTo(-16.736);

        // personalised to the trip: the offered room, with ITS photos and beds (matched by mappedRoomId, not the facade)
        assertThat(alpha.get("guests").asInt()).isEqualTo(4);
        assertThat(alpha.get("roomName").asText()).isEqualTo("Double Room for Alpha Hotel");
        assertThat(alpha.get("boardName").asText()).isEqualTo("Breakfast Included");
        assertThat(alpha.get("refundable").asBoolean()).isTrue();
        assertThat(alpha.get("roomDescription").asText()).isEqualTo("Bright double room.");
        assertThat(alpha.get("beds").get(0).asText()).isEqualTo("2 × Twin bed");
        assertThat(alpha.get("roomSizeSqm").asInt()).isEqualTo(22);
        assertThat(alpha.get("roomImageUrls")).hasSize(2);
        assertThat(alpha.get("roomImageUrls").get(0).asText()).endsWith("/room-a.jpg");
        assertThat(alpha.get("roomImageUrls").toString()).doesNotContain("other.jpg");

        // the key travelled in the header only, and only the rates endpoint was called
        assertThat(STUB.seenKeys).containsOnly(DUMMY_KEY);
        assertThat(STUB.rateBodies.get(0).get("roomMapping").asBoolean()).isTrue();
        assertThat(STUB.requests).allMatch(r -> r.equals("POST /v3.0/hotels/rates") || r.equals("GET /v3.0/data/hotel"));
        assertThat(STUB.requests.stream().filter(r -> r.startsWith("GET")).count()).isEqualTo(3);   // only the top cards
        assertThat(res.getResponse().getContentAsString()).doesNotContain(DUMMY_KEY).doesNotContain("TEMP-");
    }

    @Test
    void membersShareOneStableDeckAndMatchOnTheSameUuid() throws Exception {
        Account a = register();
        Account b = register();
        Trip trip = createTrip(a, tripBody(inDays(70), inDays(73), 2));
        join(b, trip);

        JsonNode deckA = getJson(a, "/api/trips/" + trip.id() + "/stays");
        JsonNode deckB = getJson(b, "/api/trips/" + trip.id() + "/stays");
        assertThat(ids(deckA)).containsExactlyElementsOf(ids(deckB));          // same bounded deck, same order
        assertThat(STUB.rateCalls.get()).isEqualTo(1);                          // one provider search for the trip

        String shared = deckA.get(0).get("id").asText();
        assertThat(swipe(a, trip, shared, true)).isEqualTo(201);
        assertThat(swipe(b, trip, shared, true)).isEqualTo(201);

        JsonNode matches = getJson(a, "/api/trips/" + trip.id() + "/matches");
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).get("stay").get("id").asText()).isEqualTo(shared);
        assertThat(matches.get(0).get("likedCount").asInt()).isEqualTo(2);
        assertThat(matches.get(0).get("isPerfectMatch").asBoolean()).isTrue();
        assertThat(matches.get(0).get("stay").get("priceTotal").decimalValue()).isEqualByComparingTo("300.00");

        // reload / restart: cache gone, candidates + votes persist, deck is stable, swiped card is not re-dealt
        coordinator.clear();
        JsonNode after = getJson(a, "/api/trips/" + trip.id() + "/stays");
        assertThat(ids(after)).doesNotContain(shared).hasSize(2);
        assertThat(after.get(0).get("quoteStatus").asText()).isEqualTo("EXPIRED");          // never shown as current
        assertThat(after.get(0).get("priceTotal").isNull()).isTrue();
        assertThat(STUB.rateCalls.get()).isEqualTo(1);                                       // reading never re-queries
        // liked screen after expiry: still present, price expired
        JsonNode liked = getJson(a, "/api/trips/" + trip.id() + "/liked");
        assertThat(liked.get(0).get("id").asText()).isEqualTo(shared);
        assertThat(liked.get(0).get("quoteStatus").asText()).isEqualTo("EXPIRED");

        // the other member's deck is unaffected by a's swipes
        assertThat(getJson(b, "/api/trips/" + trip.id() + "/stays")).hasSize(2);
    }

    @Test
    void sameHotelInAnotherTripGetsItsOwnQuoteAndTheSamePropertyId() throws Exception {
        STUB.priceFactor = body -> body.get("checkin").asText().equals(inDays(80)) ? 1.0 : 2.0;
        Account a = register();
        Trip t1 = createTrip(a, tripBody(inDays(80), inDays(82), 2));
        Trip t2 = createTrip(a, tripBody(inDays(90), inDays(92), 2));

        JsonNode d1 = getJson(a, "/api/trips/" + t1.id() + "/stays");
        JsonNode d2 = getJson(a, "/api/trips/" + t2.id() + "/stays");

        assertThat(d1.get(0).get("id").asText()).isEqualTo(d2.get(0).get("id").asText());   // stable property identity
        assertThat(d1.get(0).get("priceTotal").decimalValue()).isEqualByComparingTo("200.00");
        assertThat(d2.get(0).get("priceTotal").decimalValue()).isEqualByComparingTo("400.00");
        // t1 still shows its own price afterwards
        assertThat(getJson(a, "/api/trips/" + t1.id() + "/stays").get(0).get("priceTotal").decimalValue())
                .isEqualByComparingTo("200.00");
        // exactly one row per property
        assertThat(jdbc.sql("SELECT count(*) FROM stays WHERE source='LITEAPI_SANDBOX' AND external_id = :e")
                .param("e", STUB.hotels.get(0).id()).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void concurrentFirstLoadsAreCoalescedIntoOneProviderSearch() throws Exception {
        STUB.delayMs = 400;
        Account a = register();
        Account b = register();
        Trip trip = createTrip(a, tripBody(inDays(100), inDays(103), 2));
        join(b, trip);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<JsonNode> fa = pool.submit(() -> getJson(a, "/api/trips/" + trip.id() + "/stays"));
            Future<JsonNode> fb = pool.submit(() -> getJson(b, "/api/trips/" + trip.id() + "/stays"));
            assertThat(ids(fa.get(20, TimeUnit.SECONDS))).containsExactlyElementsOf(ids(fb.get(20, TimeUnit.SECONDS)));
        } finally {
            pool.shutdownNow();
        }
        assertThat(STUB.rateCalls.get()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM trip_candidates WHERE trip_id = :t").param("t", trip.id())
                .query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void concurrentTripsDiscoveringTheSameHotelsKeepOneRowEach() throws Exception {
        Account a = register();
        List<Trip> trips = new ArrayList<>();
        for (int i = 0; i < 4; i++) trips.add(createTrip(a, tripBody(inDays(110 + i * 10), inDays(113 + i * 10), 2)));

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<JsonNode>> fs = trips.stream()
                    .map(t -> pool.submit(() -> getJson(a, "/api/trips/" + t.id() + "/stays"))).toList();
            for (var f : fs) assertThat(f.get(30, TimeUnit.SECONDS)).hasSize(3);
        } finally {
            pool.shutdownNow();
        }
        for (var h : STUB.hotels) {
            assertThat(jdbc.sql("SELECT count(*) FROM stays WHERE source='LITEAPI_SANDBOX' AND external_id = :e")
                    .param("e", h.id()).query(Integer.class).single()).isEqualTo(1);
        }
    }

    // ---- refresh / unavailable / empty ---------------------------------------------------------------

    @Test
    void refreshAppendsNewPropertiesKeepsSwipedOnesAndMarksSoldOutLikedAsUnavailable() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(120), inDays(124), 2));
        JsonNode deck = getJson(a, "/api/trips/" + trip.id() + "/stays");
        String likedId = deck.get(0).get("id").asText();
        String passedId = deck.get(1).get("id").asText();
        swipe(a, trip, likedId, true);
        swipe(a, trip, passedId, false);

        // provider now: first hotel sold out, passed hotel still there, plus a brand-new one
        var old = STUB.hotels;
        var fresh = new LiteApiStubServer.Hotel("it-" + shortId() + "-new", "Delta Hotel", 28.09, -16.73, 90);
        STUB.hotels = List.of(old.get(1), old.get(2), fresh);

        MvcResult res = mvc.perform(auth(post("/api/trips/" + trip.id() + "/stays/refresh"), a)).andReturn();
        JsonNode refreshed = JSON.readTree(res.getResponse().getContentAsString());

        assertThat(res.getResponse().getHeader("X-Deck-Total")).isEqualTo("4");
        List<String> names = new ArrayList<>();
        refreshed.forEach(n -> names.add(n.get("name").asText()));
        assertThat(names).containsExactly("Charlie Hotel", "Delta Hotel");        // swiped ones are never re-dealt
        assertThat(ids(refreshed)).doesNotContain(likedId, passedId);

        JsonNode liked = getJson(a, "/api/trips/" + trip.id() + "/liked");
        assertThat(liked).hasSize(1);
        assertThat(liked.get(0).get("id").asText()).isEqualTo(likedId);
        assertThat(liked.get(0).get("quoteStatus").asText()).isEqualTo("UNAVAILABLE");
        assertThat(liked.get(0).get("priceTotal").isNull()).isTrue();
    }

    @Test
    void noAvailabilityIsAValidEmptyDeckAndNeverMockData() throws Exception {
        STUB.noAvailability = true;
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(130), inDays(133), 2));
        MvcResult res = mvc.perform(auth(get("/api/trips/" + trip.id() + "/stays"), a)).andReturn();
        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(res.getResponse().getContentAsString())).isEmpty();
        assertThat(res.getResponse().getHeader("X-Deck-Total")).isEqualTo("0");
    }

    @Test
    void providerFailuresSurfaceAsStableErrorsNeverAsMockStaysOrLeakedSecrets() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(140), inDays(143), 2));

        int[][] cases = {{401, 502}, {403, 502}, {429, 503}, {500, 503}};
        String[] codes = {"STAY_PROVIDER_AUTH", "STAY_PROVIDER_AUTH", "STAY_PROVIDER_RATE_LIMITED", "STAY_PROVIDER_UNAVAILABLE"};
        for (int i = 0; i < cases.length; i++) {
            STUB.reset();
            coordinator.clear();
            STUB.forcedStatus = cases[i][0];
            MvcResult res = mvc.perform(auth(get("/api/trips/" + trip.id() + "/stays"), a)).andReturn();
            String body = res.getResponse().getContentAsString();
            assertThat(res.getResponse().getStatus()).as("upstream " + cases[i][0]).isEqualTo(cases[i][1]);
            assertThat(JSON.readTree(body).get("code").asText()).isEqualTo(codes[i]);
            assertThat(body).doesNotContain(DUMMY_KEY).doesNotContain("stub");
        }
        assertThat(jdbc.sql("SELECT count(*) FROM trip_candidates WHERE trip_id = :t").param("t", trip.id())
                .query(Integer.class).single()).isZero();
    }

    @Test
    void legacyTripWithoutCoordinatesIsToldToRecreateNotSearchedWorldwide() throws Exception {
        Account a = register();
        UUID tripId = UUID.randomUUID();
        jdbc.sql("INSERT INTO trips (id, created_by_user_id, invite_code, location_name, radius_km, guests, vibe, start_date, end_date) "
                        + "VALUES (:id, :u, :c, 'Old place', 25, 2, 'Any', :s, :e)")
                .param("id", tripId).param("u", a.userId()).param("c", shortId().substring(0, 6))
                .param("s", java.time.LocalDate.now().plusDays(30)).param("e", java.time.LocalDate.now().plusDays(33)).update();
        jdbc.sql("INSERT INTO trip_members (id, trip_id, user_id, display_name) VALUES (gen_random_uuid(), :t, :u, 'x')")
                .param("t", tripId).param("u", a.userId()).update();

        MvcResult res = mvc.perform(auth(get("/api/trips/" + tripId + "/stays"), a)).andReturn();
        assertThat(res.getResponse().getStatus()).isEqualTo(422);
        assertThat(JSON.readTree(res.getResponse().getContentAsString()).get("code").asText()).isEqualTo("TRIP_LOCATION_MISSING");
        assertThat(STUB.rateCalls.get()).isZero();
    }

    // ---- authorization -------------------------------------------------------------------------------

    @Test
    void membershipIsEnforcedOnDeckDetailRefreshSwipesLikedAndMatches() throws Exception {
        Account member = register();
        Account outsider = register();
        Trip trip = createTrip(member, tripBody(inDays(150), inDays(153), 2));
        String stayId = getJson(member, "/api/trips/" + trip.id() + "/stays").get(0).get("id").asText();
        String base = "/api/trips/" + trip.id();

        for (String path : List.of("/stays", "/stays/" + stayId, "/liked", "/matches", "/member-liked")) {
            mvc.perform(get(base + path)).andExpect(status().isUnauthorized());
            mvc.perform(auth(get(base + path), outsider)).andExpect(status().isForbidden());
        }
        mvc.perform(post(base + "/stays/refresh")).andExpect(status().isUnauthorized());
        mvc.perform(auth(post(base + "/stays/refresh"), outsider)).andExpect(status().isForbidden());
        assertThat(swipe(outsider, trip, stayId, true)).isEqualTo(403);
        mvc.perform(auth(delete(base + "/liked/" + stayId), outsider)).andExpect(status().isForbidden());
        mvc.perform(auth(get(base + "/stays/" + stayId), member)).andExpect(status().isOk());
    }

    @Test
    void swipesOnStaysOutsideTheTripAreRejected() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(160), inDays(163), 2));
        getJson(a, "/api/trips/" + trip.id() + "/stays");
        // a real property from ANOTHER trip's deck / a random id
        UUID someStay = jdbc.sql("SELECT id FROM stays WHERE source='MOCK' LIMIT 1").query(UUID.class).single();
        assertThat(swipe(a, trip, someStay.toString(), true)).isEqualTo(404);
        assertThat(swipe(a, trip, UUID.randomUUID().toString(), true)).isEqualTo(404);
    }

    @Test
    void duplicateAndConcurrentVotesProduceOneRecord() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(170), inDays(173), 2));
        String stayId = getJson(a, "/api/trips/" + trip.id() + "/stays").get(0).get("id").asText();

        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<Integer>> fs = IntStream.range(0, 6).mapToObj(i -> pool.submit(() -> swipe(a, trip, stayId, true))).toList();
            for (var f : fs) assertThat(f.get(20, TimeUnit.SECONDS)).isEqualTo(201);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.sql("SELECT count(*) FROM swipes WHERE trip_id = :t AND stay_id = :s")
                .param("t", trip.id()).param("s", UUID.fromString(stayId)).query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void stayDetailIsTripScopedAndDoesNotCallPaidOrBookingEndpoints() throws Exception {
        Account a = register();
        Trip trip = createTrip(a, tripBody(inDays(180), inDays(184), 3));
        String stayId = getJson(a, "/api/trips/" + trip.id() + "/stays").get(1).get("id").asText();
        JsonNode detail = getJson(a, "/api/trips/" + trip.id() + "/stays/" + stayId);
        assertThat(detail.get("id").asText()).isEqualTo(stayId);
        assertThat(detail.get("priceTotal").decimalValue()).isEqualByComparingTo("600.00");   // 150 x 4 nights
        // lazily enriched once, and the SAME response already carries the enriched content (no stale session copy)
        assertThat(detail.get("description").asText()).startsWith("Rich description for");
        assertThat(detail.get("imageUrls")).hasSize(3);
        assertThat(detail.get("address").asText()).isEqualTo("1 Detail Street");
        assertThat(detail.get("rating").decimalValue()).isEqualByComparingTo("8.6");
        getJson(a, "/api/trips/" + trip.id() + "/stays/" + stayId);
        // each property's content is fetched at most once (top cards are enriched with the deck, not per card on every view)
        assertThat(STUB.requests.stream().filter(r -> r.endsWith("/data/hotel")).count()).isLessThanOrEqualTo(3);
        assertThat(STUB.requests).allMatch(r -> r.contains("/hotels/rates") || r.contains("/data/hotel"));
        assertThat(STUB.requests).noneMatch(r -> r.contains("book") || r.contains("pay"));
    }

    // ---- trip creation -------------------------------------------------------------------------------

    @Test
    void tripCreationValidatesCoordinatesRadiusGuestsAndDates() throws Exception {
        Account a = register();
        Map<String, Object> ok = tripBody(inDays(20), inDays(25), 4);
        assertThat(createTrip(a, ok)).isNotNull();

        record Case(String name, Map<String, Object> body) {}
        List<Case> bad = new ArrayList<>();
        bad.add(new Case("lat only", override(ok, "longitude", null)));
        bad.add(new Case("lat out of range", override(ok, "latitude", 91)));
        bad.add(new Case("lon out of range", override(ok, "longitude", -181)));
        bad.add(new Case("no coordinates in sandbox mode", override(override(ok, "latitude", null), "longitude", null)));
        bad.add(new Case("zero radius", override(ok, "radiusKm", 0)));
        bad.add(new Case("huge radius", override(ok, "radiusKm", 5000)));
        bad.add(new Case("zero guests", override(ok, "guests", 0)));
        bad.add(new Case("too many guests", override(ok, "guests", 50)));
        bad.add(new Case("checkin in the past", override(ok, "startDate", "2020-01-01")));
        bad.add(new Case("checkout == checkin", override(ok, "endDate", ok.get("startDate"))));
        bad.add(new Case("checkout before checkin", override(ok, "endDate", inDays(10))));
        for (Case c : bad) {
            MvcResult r = mvc.perform(auth(post("/api/trips"), a).contentType(MediaType.APPLICATION_JSON)
                    .content(JSON.writeValueAsString(c.body()))).andReturn();
            assertThat(r.getResponse().getStatus()).as(c.name()).isEqualTo(400);
        }
        // coordinates persisted
        Trip t = createTrip(a, ok);
        assertThat(jdbc.sql("SELECT latitude FROM trips WHERE id = :t").param("t", t.id()).query(java.math.BigDecimal.class).single())
                .isEqualByComparingTo("28.092");
    }

    private static Map<String, Object> override(Map<String, Object> m, String k, Object v) {
        Map<String, Object> c = new HashMap<>(m);
        if (v == null) c.remove(k); else c.put(k, v);
        return c;
    }

    private static List<String> ids(JsonNode deck) {
        List<String> out = new ArrayList<>();
        deck.forEach(n -> out.add(n.get("id").asText()));
        return out;
    }
}
