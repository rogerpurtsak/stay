package com.stay.integration;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Offline default mode: the seeded demo data keeps working end to end, with no provider and no API key. */
@SpringBootTest
@AutoConfigureMockMvc
class MockModeIntegrationTest extends IntegrationTestBase {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        SharedPostgresProps.register(r);
        r.add("stay.provider.mode", () -> "mock");   // independent of any STAY_PROVIDER in the developer's shell
    }

    @Test
    void seededDeckSwipingAndMatchingStillWorkWithoutCoordinates() throws Exception {
        Account a = register();
        Account b = register();
        Map<String, Object> body = new HashMap<>(tripBody(inDays(40), inDays(44), 2));
        body.remove("latitude");
        body.remove("longitude");                      // legacy-style trip: mock mode does not need coordinates
        body.put("vibe", "Beach");
        Trip trip = createTrip(a, body);
        join(b, trip);

        MvcResult res = mvc.perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/trips/" + trip.id() + "/stays"), a)).andReturn();
        JsonNode deck = JSON.readTree(res.getResponse().getContentAsString());

        assertThat(deck.size()).isGreaterThan(3);
        int total = Integer.parseInt(res.getResponse().getHeader("X-Deck-Total"));
        assertThat(total).isEqualTo(deck.size());
        for (JsonNode s : deck) {
            assertThat(s.get("source").asText()).isEqualTo("MOCK");
            assertThat(s.get("vibeTags").toString()).contains("Beach");
            assertThat(s.get("bookingAvailable").asBoolean()).isTrue();            // existing demo links preserved
            assertThat(s.get("bookingUrl").asText()).startsWith("https://www.booking.com");
            assertThat(s.get("priceTotal").decimalValue())
                    .isEqualByComparingTo(s.get("priceFrom").decimalValue().multiply(java.math.BigDecimal.valueOf(4)));
            assertThat(s.get("quoteStatus").asText()).isEqualTo("CURRENT");
        }
        // deterministic order
        List<String> names = new ArrayList<>();
        deck.forEach(n -> names.add(n.get("name").asText()));
        assertThat(names).isSorted();

        String stayId = deck.get(0).get("id").asText();
        assertThat(swipe(a, trip, stayId, true)).isEqualTo(201);
        assertThat(swipe(b, trip, stayId, true)).isEqualTo(201);
        JsonNode matches = getJson(b, "/api/trips/" + trip.id() + "/matches");
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).get("stay").get("id").asText()).isEqualTo(stayId);
        assertThat(matches.get(0).get("isPerfectMatch").asBoolean()).isTrue();

        JsonNode memberLiked = getJson(a, "/api/trips/" + trip.id() + "/member-liked");
        assertThat(memberLiked).hasSize(2);
        assertThat(memberLiked.get(0).get("likedStays").get(0).get("id").asText()).isEqualTo(stayId);
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/stays").size()).isEqualTo(deck.size() - 1);
    }

    @Test
    void mockModeRejectsNothingItDidBeforeButStillValidatesDates() throws Exception {
        Account a = register();
        MvcResult r = mvc.perform(auth(post("/api/trips"), a).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(tripBody(inDays(10), inDays(10), 2)))).andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(400);
    }
}
