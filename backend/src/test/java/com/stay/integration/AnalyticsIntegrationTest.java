package com.stay.integration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.stay.analytics.AnalyticsLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Issue #50: structured analytics events are emitted once per real action, never for duplicates or sandbox bookings. */
@SpringBootTest
@AutoConfigureMockMvc
class AnalyticsIntegrationTest extends IntegrationTestBase {

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        SharedPostgresProps.register(r);
        r.add("stay.provider.mode", () -> "mock");
    }

    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private final Logger analyticsLogger = (Logger) LoggerFactory.getLogger(AnalyticsLogger.LOGGER_NAME);

    @BeforeEach
    void capture() {
        appender.start();
        analyticsLogger.addAppender(appender);
    }

    @AfterEach
    void release() {
        analyticsLogger.detachAppender(appender);
    }

    /** Parsed events for one trip (other tests may share the logger). */
    private List<JsonNode> events(Trip trip, String type) throws Exception {
        List<JsonNode> out = new ArrayList<>();
        for (ILoggingEvent e : List.copyOf(appender.list)) {
            JsonNode n = JSON.readTree(e.getFormattedMessage());
            if (n.get("event").asText().equals(type) && n.path("tripId").asText().equals(trip.id().toString())) out.add(n);
        }
        return out;
    }

    private String firstStay(Account a, Trip t) throws Exception {
        return getJson(a, "/api/trips/" + t.id() + "/stays").get(0).get("id").asText();
    }

    private Trip newTrip(Account owner, Account... friends) throws Exception {
        Trip t = createTrip(owner, tripBody(inDays(30), inDays(33), 2));
        for (Account f : friends) join(f, t);
        return t;
    }

    @Test
    void tripCreatedAndFriendJoinedAreEmittedOncePerNewMember() throws Exception {
        Account a = register();
        Account b = register();
        Trip trip = createTrip(a, tripBody(inDays(30), inDays(33), 3));

        List<JsonNode> created = events(trip, "trip_created");
        assertThat(created).hasSize(1);
        JsonNode e = created.get(0);
        assertThat(e.get("userId").asText()).isEqualTo(a.userId().toString());
        assertThat(e.get("guests").asInt()).isEqualTo(3);
        assertThat(e.get("nights").asInt()).isEqualTo(3);
        assertThat(e.get("hasCoordinates").asBoolean()).isTrue();
        assertThat(e.get("providerMode").asText()).isEqualTo("MOCK");
        assertThat(e.has("ts")).isTrue();
        assertThat(e.toString()).doesNotContain("Testville").doesNotContain(trip.inviteCode()); // no destination or invite code

        join(b, trip);
        join(b, trip);                                   // re-joining is idempotent and not a new friend
        join(a, trip);                                   // the creator "joining" their own trip is not either
        List<JsonNode> joined = events(trip, "friend_joined");
        assertThat(joined).hasSize(1);
        assertThat(joined.get(0).get("userId").asText()).isEqualTo(b.userId().toString());
        assertThat(joined.get(0).get("guest").asBoolean()).isFalse();
        assertThat(joined.get(0).get("memberCount").asInt()).isEqualTo(2);

        // guest join with the same token twice: one member, one event, no error
        String guestBody = JSON.writeValueAsString(Map.of("displayName", "Guest", "guestToken", "gt-" + UUID.randomUUID()));
        for (int i = 0; i < 2; i++) {
            int status = mvc.perform(post("/api/trips/" + trip.inviteCode() + "/join").contentType(MediaType.APPLICATION_JSON)
                    .content(guestBody)).andReturn().getResponse().getStatus();
            assertThat(status).isEqualTo(200);
        }
        assertThat(events(trip, "friend_joined")).hasSize(2);
        assertThat(events(trip, "friend_joined").get(1).get("guest").asBoolean()).isTrue();
        assertThat(events(trip, "friend_joined").get(1).has("userId")).isFalse();
    }

    @Test
    void rejectedTripCreationEmitsNothing() throws Exception {
        Account a = register();
        int before = appender.list.size();
        int status = mvc.perform(auth(post("/api/trips"), a).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(tripBody(inDays(10), inDays(10), 2)))).andReturn().getResponse().getStatus();
        assertThat(status).isEqualTo(400);
        assertThat(appender.list.subList(before, appender.list.size()))
                .noneMatch(e -> e.getFormattedMessage().contains("trip_created") && e.getFormattedMessage().contains(a.userId().toString()));
    }

    @Test
    void everyNewVoteIsASwipeAndLikesAreAlsoLikeEventsButDuplicatesAreNot() throws Exception {
        Account a = register();
        Trip trip = newTrip(a);
        JsonNode deck = getJson(a, "/api/trips/" + trip.id() + "/stays");
        String passed = deck.get(0).get("id").asText();
        String liked = deck.get(1).get("id").asText();

        assertThat(swipe(a, trip, passed, false)).isEqualTo(201);
        assertThat(swipe(a, trip, liked, true)).isEqualTo(201);
        assertThat(swipe(a, trip, liked, true)).isEqualTo(201);    // retried request
        assertThat(swipe(a, trip, passed, true)).isEqualTo(201);   // changing a vote is not a new vote

        List<JsonNode> swipes = events(trip, "swipe_made");
        assertThat(swipes).hasSize(2);
        assertThat(swipes.get(0).get("stayId").asText()).isEqualTo(passed);
        assertThat(swipes.get(0).get("liked").asBoolean()).isFalse();
        assertThat(swipes.get(0).get("source").asText()).isEqualTo("MOCK");
        assertThat(swipes.get(1).get("liked").asBoolean()).isTrue();

        List<JsonNode> likes = events(trip, "like_made");
        assertThat(likes).hasSize(1);
        assertThat(likes.get(0).get("stayId").asText()).isEqualTo(liked);
        assertThat(events(trip, "match_created")).isEmpty();          // one member alone never matches
    }

    @Test
    void matchCreatedOnceWhenTheSecondMemberLikesAndNeverAgain() throws Exception {
        Account a = register();
        Account b = register();
        Account c = register();
        Trip trip = newTrip(a, b, c);
        String stay = firstStay(a, trip);

        swipe(a, trip, stay, true);
        assertThat(events(trip, "match_created")).isEmpty();
        swipe(b, trip, stay, true);
        List<JsonNode> matches = events(trip, "match_created");
        assertThat(matches).hasSize(1);
        JsonNode m = matches.get(0);
        assertThat(m.get("stayId").asText()).isEqualTo(stay);
        assertThat(m.get("userId").asText()).isEqualTo(b.userId().toString());
        assertThat(m.get("likeCount").asInt()).isEqualTo(2);
        assertThat(m.get("memberCount").asInt()).isEqualTo(3);

        swipe(c, trip, stay, true);                                   // a third like grows the match, it is not a new one
        swipe(b, trip, stay, true);                                   // duplicate
        mvc.perform(auth(delete("/api/trips/" + trip.id() + "/liked/" + stay), b)).andReturn();
        swipe(b, trip, stay, true);                                   // unlike then like again
        assertThat(events(trip, "match_created")).hasSize(1);
        assertThat(getJson(a, "/api/trips/" + trip.id() + "/matches")).hasSize(1);
    }

    @Test
    void concurrentLikesProduceExactlyOneMatchCreatedPerStay() throws Exception {
        Account[] members = { register(), register(), register(), register(), register() };
        Trip trip = newTrip(members[0], Arrays.copyOfRange(members, 1, members.length));
        JsonNode deck = getJson(members[0], "/api/trips/" + trip.id() + "/stays");
        List<String> stays = List.of(deck.get(0).get("id").asText(), deck.get(1).get("id").asText(), deck.get(2).get("id").asText());

        ExecutorService pool = Executors.newFixedThreadPool(members.length);
        try {
            for (String stay : stays) {
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Integer>> results = new ArrayList<>();
                for (Account m : members) {
                    results.add(pool.submit(() -> { start.await(); return swipe(m, trip, stay, true); }));
                }
                start.countDown();
                for (Future<Integer> f : results) assertThat(f.get(30, TimeUnit.SECONDS)).isEqualTo(201);
            }
        } finally {
            pool.shutdownNow();
        }

        List<JsonNode> matches = events(trip, "match_created");
        assertThat(matches).extracting(n -> n.get("stayId").asText()).containsExactlyInAnyOrderElementsOf(stays);
        assertThat(events(trip, "like_made")).hasSize(stays.size() * members.length);
    }

    @Test
    void bookingClickIsRecordedOnlyForBookableStaysInTheTrip() throws Exception {
        Account a = register();
        Account outsider = register();
        Trip trip = newTrip(a);
        String stay = firstStay(a, trip);
        String path = "/api/trips/" + trip.id() + "/events";
        String body = JSON.writeValueAsString(Map.of("type", "booking_button_clicked", "stayId", stay));

        assertThat(mvc.perform(auth(post(path), a).contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getStatus()).isEqualTo(202);
        List<JsonNode> clicks = events(trip, "booking_button_clicked");
        assertThat(clicks).hasSize(1);
        assertThat(clicks.get(0).get("stayId").asText()).isEqualTo(stay);
        assertThat(clicks.get(0).get("source").asText()).isEqualTo("MOCK");

        // not logged in / not a member / server-side event type / stay outside the deck
        assertThat(mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(mvc.perform(auth(post(path), outsider).contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse().getStatus()).isEqualTo(403);
        String forged = JSON.writeValueAsString(Map.of("type", "match_created", "stayId", stay));
        assertThat(mvc.perform(auth(post(path), a).contentType(MediaType.APPLICATION_JSON).content(forged)).andReturn().getResponse().getStatus()).isEqualTo(400);
        String foreign = JSON.writeValueAsString(Map.of("type", "booking_button_clicked", "stayId", UUID.randomUUID()));
        assertThat(mvc.perform(auth(post(path), a).contentType(MediaType.APPLICATION_JSON).content(foreign)).andReturn().getResponse().getStatus()).isEqualTo(404);

        assertThat(events(trip, "booking_button_clicked")).hasSize(1);
        assertThat(events(trip, "match_created")).isEmpty();
    }

    @Test
    void bookingClickForASandboxPropertyIsRejectedAndNotLogged() throws Exception {
        Account a = register();
        Trip trip = newTrip(a);
        // a LiteAPI sandbox property in this trip's deck, even with a (stale) link in the row
        UUID sandboxStay = jdbc.sql("INSERT INTO stays (id, name, location_name, source, external_id, booking_url) "
                        + "VALUES (gen_random_uuid(), 'Sandbox Hotel', 'Tallinn', 'LITEAPI_SANDBOX', :e, 'https://example.test/book') RETURNING id")
                .param("e", "lp" + UUID.randomUUID()).query(UUID.class).single();
        jdbc.sql("INSERT INTO trip_candidates (trip_id, stay_id, position) VALUES (:t, :s, 100000)")
                .param("t", trip.id()).param("s", sandboxStay).update();

        var res = mvc.perform(auth(post("/api/trips/" + trip.id() + "/events"), a).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("type", "booking_button_clicked", "stayId", sandboxStay)))).andReturn();
        assertThat(res.getResponse().getStatus()).isEqualTo(422);
        assertThat(JSON.readTree(res.getResponse().getContentAsString()).get("code").asText()).isEqualTo("BOOKING_NOT_AVAILABLE");
        assertThat(events(trip, "booking_button_clicked")).isEmpty();

        // swiping a sandbox property is still a normal, correctly attributed vote
        assertThat(swipe(a, trip, sandboxStay.toString(), true)).isEqualTo(201);
        assertThat(events(trip, "like_made").get(0).get("source").asText()).isEqualTo("LITEAPI_SANDBOX");
    }
}
