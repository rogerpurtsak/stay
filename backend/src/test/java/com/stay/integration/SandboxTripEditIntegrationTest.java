package com.stay.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.stay.stays.SearchCoordinator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Issue #57 in liteapi-sandbox mode (loopback stub): edits re-search the provider, radius pruning, filters on quotes. */
@SpringBootTest
@AutoConfigureMockMvc
class SandboxTripEditIntegrationTest extends IntegrationTestBase {

    private static final LiteApiStubServer STUB = new LiteApiStubServer();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        SharedPostgresProps.register(r);
        r.add("stay.provider.mode", () -> "liteapi-sandbox");
        r.add("liteapi.sandbox-key", () -> "integration-dummy-key");
        r.add("liteapi.base-url", STUB::baseUrl);
        r.add("stay.deck.min-refresh-interval-seconds", () -> "0");
        r.add("stay.scheduling.enabled", () -> "false");
    }

    @Autowired SearchCoordinator coordinator;

    // trip centre is 28.092,-16.736 (see tripBody); "far" is ~45 km north
    private LiteApiStubServer.Hotel near1, near2, far, extra;

    @BeforeEach
    void reset() {
        STUB.reset();
        coordinator.clear();
        String p = UUID.randomUUID().toString().substring(0, 8);
        near1 = new LiteApiStubServer.Hotel("ed-" + p + "-n1", "Near One", 28.092, -16.736, 90, 4);
        near2 = new LiteApiStubServer.Hotel("ed-" + p + "-n2", "Near Two", 28.10, -16.74, 150, 5);
        far = new LiteApiStubServer.Hotel("ed-" + p + "-far", "Far Away", 28.50, -16.70, 60, 3);
        extra = new LiteApiStubServer.Hotel("ed-" + p + "-x", "Extra Hotel", 28.30, -16.70, 70, -1);   // no star class
    }

    private MockHttpServletResponse send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b,
                                         Account a, Object body) throws Exception {
        return mvc.perform(auth(b, a).contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)))
                .andReturn().getResponse();
    }

    private Map<String, Object> trip(int radiusKm) {
        Map<String, Object> b = new HashMap<>(tripBody(inDays(60), inDays(63), 2));
        b.put("radiusKm", radiusKm);
        return b;
    }

    private static List<String> names(JsonNode deck) {
        List<String> out = new ArrayList<>();
        deck.forEach(n -> out.add(n.get("name").asText()));
        return out;
    }

    private String idOf(JsonNode deck, String name) {
        for (JsonNode n : deck) if (n.get("name").asText().equals(name)) return n.get("id").asText();
        throw new AssertionError(name + " not in deck");
    }

    @Test
    void newDatesTriggerAFreshProviderSearchWithTheNewDatesAndPrices() throws Exception {
        STUB.hotels = List.of(near1, near2);
        Account a = register();
        Trip t = createTrip(a, trip(10));
        JsonNode first = getJson(a, "/api/trips/" + t.id() + "/stays");
        assertThat(first.get(0).get("priceTotal").decimalValue()).isEqualByComparingTo("270.00");   // 90 x 3 nights
        swipe(a, t, idOf(first, "Near One"), true);
        int calls = STUB.rateCalls.get();

        assertThat(send(patch("/api/trips/" + t.id()), a, Map.of("startDate", inDays(70), "endDate", inDays(75))).getStatus()).isEqualTo(200);
        JsonNode after = getJson(a, "/api/trips/" + t.id() + "/stays");

        assertThat(STUB.rateCalls.get()).isEqualTo(calls + 1);
        JsonNode body = STUB.rateBodies.get(STUB.rateBodies.size() - 1);
        assertThat(body.get("checkin").asText()).isEqualTo(inDays(70));
        assertThat(body.get("checkout").asText()).isEqualTo(inDays(75));
        assertThat(names(after)).containsExactlyInAnyOrder("Near One", "Near Two");                  // vote reset: Near One is back
        assertThat(after.get(0).get("nights").asInt()).isEqualTo(5);
        assertThat(after.get(0).get("priceTotal").decimalValue()).isEqualByComparingTo("450.00");
    }

    @Test
    void aSmallerRadiusDropsFarPropertiesWithTheirVotesAndKeepsTheRest() throws Exception {
        STUB.hotels = List.of(near1, near2, far);
        Account a = register();
        Account b = register();
        Trip t = createTrip(a, trip(100));
        join(b, t);
        JsonNode deck = getJson(a, "/api/trips/" + t.id() + "/stays");
        assertThat(names(deck)).contains("Far Away");
        for (Account m : List.of(a, b)) {
            swipe(m, t, idOf(deck, "Far Away"), true);
            swipe(m, t, idOf(deck, "Near One"), true);
        }
        assertThat(getJson(a, "/api/trips/" + t.id() + "/matches")).hasSize(2);

        JsonNode r = JSON.readTree(send(patch("/api/trips/" + t.id()), a, Map.of("radiusKm", 10)).getContentAsString());
        assertThat(r.get("votesReset").asBoolean()).isFalse();
        assertThat(r.get("removedStays").asInt()).isEqualTo(1);

        JsonNode matches = getJson(a, "/api/trips/" + t.id() + "/matches");
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).get("stay").get("name").asText()).isEqualTo("Near One");          // votes kept
        assertThat(names(getJson(b, "/api/trips/" + t.id() + "/liked"))).containsExactly("Near One");
        assertThat(names(getJson(a, "/api/trips/" + t.id() + "/stays"))).containsExactly("Near Two");
    }

    @Test
    void aWiderRadiusAppendsNewlyFoundPropertiesWithoutResettingVotes() throws Exception {
        STUB.hotels = List.of(near1, near2);
        Account a = register();
        Trip t = createTrip(a, trip(10));
        JsonNode deck = getJson(a, "/api/trips/" + t.id() + "/stays");
        swipe(a, t, idOf(deck, "Near One"), true);

        STUB.hotels = List.of(near1, near2, far);                     // the provider now finds more within 100 km
        send(patch("/api/trips/" + t.id()), a, Map.of("radiusKm", 100));
        JsonNode after = getJson(a, "/api/trips/" + t.id() + "/stays");

        assertThat(STUB.rateBodies.get(STUB.rateBodies.size() - 1).get("radius").asInt()).isEqualTo(100_000);
        assertThat(names(after)).containsExactly("Near Two", "Far Away");                             // appended, Near One still voted
        assertThat(names(getJson(a, "/api/trips/" + t.id() + "/liked"))).containsExactly("Near One");
        int calls = STUB.rateCalls.get();
        getJson(a, "/api/trips/" + t.id() + "/stays");
        assertThat(STUB.rateCalls.get()).isEqualTo(calls);                                           // searched once per edit
    }

    @Test
    void budgetAndStarFiltersUseTheTripsQuotesAndNeverGuessUnknownStars() throws Exception {
        STUB.hotels = List.of(near1, near2, far, extra);
        Account a = register();
        Trip t = createTrip(a, trip(100));
        assertThat(getJson(a, "/api/trips/" + t.id() + "/stays")).hasSize(4);

        send(put("/api/trips/" + t.id() + "/filters"), a, Map.of("maxPricePerPerson", 50));
        assertThat(names(getJson(a, "/api/trips/" + t.id() + "/stays"))).containsExactly("Near One", "Far Away", "Extra Hotel");

        // 3 nights, 2 guests: €90/night is €45 per person per night
        send(put("/api/trips/" + t.id() + "/filters"), a, Map.of("minPricePerPerson", 40, "maxPricePerPerson", 80));
        assertThat(names(getJson(a, "/api/trips/" + t.id() + "/stays"))).containsExactly("Near One", "Near Two");
        List<Double> pp = new ArrayList<>();
        getJson(a, "/api/trips/" + t.id() + "/stays/prices").get("prices").forEach(n -> pp.add(n.asDouble()));
        assertThat(pp).containsExactly(30.0, 35.0, 45.0, 75.0);

        send(put("/api/trips/" + t.id() + "/filters"), a, Map.of("maxPricePerPerson", 50, "minStars", 4));
        assertThat(names(getJson(a, "/api/trips/" + t.id() + "/stays"))).containsExactly("Near One");  // Extra has no star class

        send(put("/api/trips/" + t.id() + "/filters"), a, Map.of("sort", "PRICE_ASC"));
        var res = mvc.perform(auth(get("/api/trips/" + t.id() + "/stays"), a)).andReturn().getResponse();
        assertThat(names(JSON.readTree(res.getContentAsString()))).containsExactly("Far Away", "Extra Hotel", "Near One", "Near Two");
        assertThat(res.getHeader("X-Deck-Hidden-By-Filters")).isEqualTo("0");

        // after the quote TTL a budget cannot be checked: the card stays (price expired) instead of disappearing
        coordinator.clear();
        send(put("/api/trips/" + t.id() + "/filters"), a, Map.of("maxPricePerPerson", 50));
        JsonNode expired = getJson(a, "/api/trips/" + t.id() + "/stays");
        assertThat(expired).hasSize(4);
        assertThat(expired.get(0).get("quoteStatus").asText()).isEqualTo("EXPIRED");
    }

    @Test
    void aSearchStillRunningForTheOldDatesIsDiscardedAndRedoneForTheNewOnes() throws Exception {
        STUB.hotels = List.of(near1);
        Account a = register();
        Trip t = createTrip(a, trip(10));
        STUB.delayMs = 1500;

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<JsonNode> loading = pool.submit(() -> getJson(a, "/api/trips/" + t.id() + "/stays"));
            long deadline = System.currentTimeMillis() + 5000;
            // requests is recorded when the call arrives (rateCalls only after the stub's delay)
            while (STUB.requests.stream().noneMatch(r -> r.endsWith("/hotels/rates")) && System.currentTimeMillis() < deadline) Thread.sleep(20);
            // the owner fixes the dates while the first search (old dates) is in flight
            assertThat(send(patch("/api/trips/" + t.id()), a, Map.of("startDate", inDays(80), "endDate", inDays(84))).getStatus())
                    .isEqualTo(200);
            JsonNode deck = loading.get(20, TimeUnit.SECONDS);

            assertThat(STUB.rateCalls.get()).isEqualTo(2);
            assertThat(STUB.rateBodies.get(1).get("checkin").asText()).isEqualTo(inDays(80));
            assertThat(deck).hasSize(1);
            assertThat(deck.get(0).get("nights").asInt()).isEqualTo(4);                           // priced for the new dates
            assertThat(deck.get(0).get("priceTotal").decimalValue()).isEqualByComparingTo("360.00");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void thePriceListRequotesWhenEveryQuoteHasExpired() throws Exception {
        STUB.hotels = List.of(near1, far);
        Account a = register();
        Trip t = createTrip(a, trip(100));
        getJson(a, "/api/trips/" + t.id() + "/stays");
        int calls = STUB.rateCalls.get();

        coordinator.clear();                                          // e.g. after a backend restart
        JsonNode p = getJson(a, "/api/trips/" + t.id() + "/stays/prices");
        assertThat(p.get("prices")).hasSize(2);
        assertThat(STUB.rateCalls.get()).isEqualTo(calls + 1);
        getJson(a, "/api/trips/" + t.id() + "/stays/prices");
        assertThat(STUB.rateCalls.get()).isEqualTo(calls + 1);       // current prices: no new call
    }
}
