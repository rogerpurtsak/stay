package com.stay.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Shared helpers: register users, create/join trips, call the API with a bearer token. */
abstract class IntegrationTestBase {

    protected static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcClient jdbc;

    protected record Account(UUID userId, String token) {}

    protected Account register() throws Exception {
        String email = "user" + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6) + "@test.local";
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("email", email, "password", "pw-12345", "displayName", "U" + email.charAt(4)))))
                .andReturn();
        JsonNode n = JSON.readTree(r.getResponse().getContentAsString());
        return new Account(UUID.fromString(n.get("userId").asText()), n.get("token").asText());
    }

    protected static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, Account a) {
        return a == null ? b : b.header("Authorization", "Bearer " + a.token());
    }

    protected Map<String, Object> tripBody(String checkin, String checkout, int guests) {
        return Map.of("locationName", "Testville, Spain", "latitude", 28.092, "longitude", -16.736,
                "radiusKm", 10, "guests", guests, "vibe", "Any", "startDate", checkin, "endDate", checkout);
    }

    protected static String inDays(int n) {
        return LocalDate.now().plusDays(n).toString();
    }

    protected record Trip(UUID id, String inviteCode) {}

    protected Trip createTrip(Account a, Map<String, Object> body) throws Exception {
        MvcResult r = mvc.perform(auth(post("/api/trips"), a).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body))).andReturn();
        if (r.getResponse().getStatus() != 200) {
            throw new AssertionError("create trip failed: " + r.getResponse().getStatus() + " " + r.getResponse().getContentAsString());
        }
        JsonNode n = JSON.readTree(r.getResponse().getContentAsString());
        return new Trip(UUID.fromString(n.get("tripId").asText()), n.get("inviteCode").asText());
    }

    protected void join(Account a, Trip t) throws Exception {
        mvc.perform(auth(post("/api/trips/" + t.inviteCode() + "/join"), a).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn();
    }

    protected JsonNode getJson(Account a, String path) throws Exception {
        return JSON.readTree(mvc.perform(auth(get(path), a)).andReturn().getResponse().getContentAsString());
    }

    protected int swipe(Account a, Trip t, String stayId, boolean liked) throws Exception {
        return mvc.perform(auth(post("/api/trips/" + t.id() + "/swipes"), a).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("stayId", stayId, "liked", liked))))
                .andReturn().getResponse().getStatus();
    }
}
