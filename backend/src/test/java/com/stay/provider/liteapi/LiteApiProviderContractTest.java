package com.stay.provider.liteapi;

import com.stay.common.StayApiException;
import com.stay.provider.*;
import com.stay.provider.ProviderException.Kind;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.response.MockRestResponseCreators;

import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.LocalDate;

import static com.stay.provider.liteapi.LiteApiTestSupport.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/**
 * HTTP contract tests against a local mock server. Fixtures are minimal and SYNTHETIC (derived from the
 * documented schema); they are not captured sandbox responses.
 */
class LiteApiProviderContractTest {

    private static org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    // ---- request shape -----------------------------------------------------------------------------

    @Test
    void sendsDocumentedRatesRequest() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-API-Key", DUMMY_KEY))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header(HttpHeaders.CONTENT_TYPE, org.hamcrest.Matchers.startsWith("application/json")))
                .andExpect(jsonPath("$.checkin").value("2027-03-13"))
                .andExpect(jsonPath("$.checkout").value("2027-03-19"))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.guestNationality").value("EE"))
                .andExpect(jsonPath("$.occupancies.length()").value(1))
                .andExpect(jsonPath("$.occupancies[0].adults").value(4))
                .andExpect(jsonPath("$.latitude").value(28.092))
                .andExpect(jsonPath("$.longitude").value(-16.736))
                .andExpect(jsonPath("$.radius").value(10000))
                .andExpect(jsonPath("$.limit").value(40))
                .andExpect(jsonPath("$.maxRatesPerHotel").value(1))
                .andExpect(jsonPath("$.roomMapping").value(true))   // links the offer to room photos/beds
                .andExpect(jsonPath("$.includeHotelData").value(true))
                .andExpect(jsonPath("$.timeout").value(8))
                .andExpect(jsonPath("$.hotelIds").doesNotExist())
                .andRespond(json(fixture("rates-combined.json")));

        t.provider.search(criteria());
        t.server.verify();
    }

    // ---- merge + mapping ---------------------------------------------------------------------------

    @Test
    void mergesHotelMetadataWithPricesAndFiltersInvalidCards() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(fixture("rates-combined.json")));

        SearchResult r = t.provider.search(criteria());

        // lp1002 (only USD), lp1003 (outside radius), lp1004 (room too small), duplicate and invalid ids are dropped
        assertThat(r.listings()).hasSize(1);
        ProviderListing l = r.listings().get(0);
        assertThat(l.property().externalId()).isEqualTo("lp1001");
        assertThat(l.property().name()).isEqualTo("Test Harbour Hotel");
        assertThat(l.property().locationName()).isEqualTo("Testville, Spain");
        assertThat(l.property().address()).isEqualTo("1 Test Street");
        assertThat(l.property().rating()).isEqualByComparingTo("4.3");   // fixture value; real sandbox uses 0-10
        assertThat(l.property().starRating()).isEqualTo(4);
        assertThat(l.property().reviewCount()).isEqualTo(120);
        // https only: the http thumbnail is rejected
        assertThat(l.property().imageUrls()).containsExactly("https://img.example/lp1001/main.jpg");

        // cheapest complete offer only (never summed with the 720 alternative): 600 EUR / 6 nights = 100.00
        ProviderQuote q = l.quote();
        assertThat(q.total()).isEqualByComparingTo("600.00");
        assertThat(q.currency()).isEqualTo("EUR");
        assertThat(q.nights()).isEqualTo(6);
        assertThat(q.nightly()).isEqualByComparingTo("100.00");
        assertThat(q.taxStatus()).isEqualTo(ProviderQuote.TaxStatus.EXTRA_DUE_AT_PROPERTY);
        assertThat(q.extraFees()).isEqualByComparingTo("12.50");
        // what the price buys: the cheapest offer's room, linked to room content by mappedRoomId
        assertThat(q.room().roomId()).isEqualTo("4242");
        assertThat(q.room().name()).isEqualTo("Family room (no breakfast)");
        assertThat(q.room().boardName()).isEqualTo("Room Only");
        assertThat(q.room().refundable()).isFalse();
        assertThat(r.source()).isEqualTo(StaySource.LITEAPI_SANDBOX);
    }

    @Test
    void noAvailabilityErrorCodeInHttp200IsAValidEmptyResult() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(
                json("{\"error\":{\"code\":2001,\"message\":\"no availability found\"}}"));
        assertThat(t.provider.search(criteria()).listings()).isEmpty();
    }

    @Test
    void emptyDataIsAValidEmptyResult() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json("{\"data\":[],\"hotels\":[]}"));
        assertThat(t.provider.search(criteria()).listings()).isEmpty();
    }

    // ---- bounded fallback --------------------------------------------------------------------------

    @Test
    void fallsBackToBoundedMetadataRequestsWhenHotelsAreMissing() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(fixture("rates-without-hotels.json")));
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE + "/data/hotels?hotelIds=lp2001%2Clp2002&limit=40")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-API-Key", DUMMY_KEY))
                .andRespond(json(fixture("hotels-list.json")));
        // lp2002 is not in the list: one lazy single-hotel lookup, not one per card
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE + "/data/hotel?hotelId=lp2002")))
                .andRespond(json(fixture("hotel-detail.json")));

        SearchResult r = t.provider.search(criteria());

        assertThat(r.listings()).extracting(l -> l.property().externalId()).containsExactly("lp2001", "lp2002");
        ProviderProperty one = r.listings().get(0).property();
        assertThat(one.description()).isEqualTo("Sea view & pool.");     // HTML stripped
        ProviderProperty two = r.listings().get(1).property();
        assertThat(two.imageUrls()).containsExactly(
                "https://img.example/lp2002/a-hd.jpg", "https://img.example/lp2002/b-hd.jpg",
                "https://img.example/lp2002/main.jpg");                  // default first, https only, deduped
        assertThat(two.rating()).isEqualByComparingTo("4.6");
        assertThat(r.listings().get(1).quote().total()).isEqualByComparingTo("480.00");
        t.server.verify();
    }

    @Test
    void hotelWithoutResolvableContentIsSkippedNotFabricated() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(fixture("rates-without-hotels.json")));
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE + "/data/hotels?")))
                .andRespond(json("{\"data\":[]}"));
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE + "/data/hotel?hotelId=lp2001")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON).body("{\"error\":{\"code\":404}}"));
        // 404 on a detail lookup surfaces as REJECTED: the search fails loudly rather than inventing a card
        assertThatThrownBy(() -> t.provider.search(criteria()))
                .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.REJECTED));
    }

    @Test
    void detailLookups() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(BASE + "/data/hotel?hotelId=lp2002")))
                .andRespond(json(fixture("hotel-detail.json")));
        var p = t.provider.fetchDetails("lp2002").orElseThrow();
        assertThat(p.description()).isEqualTo("Quiet hotel. Free parking.");
        assertThat(p.starRating()).isEqualTo(4);
        assertThat(p.rooms()).hasSize(1);                                  // the id-less room is dropped
        var room = p.rooms().get(0);
        assertThat(room.id()).isEqualTo("7");
        assertThat(room.name()).isEqualTo("Twin Room");
        assertThat(room.description()).isEqualTo("Two single beds.");
        assertThat(room.beds()).containsExactly("2 × Twin bed");
        assertThat(room.sizeSqm()).isEqualTo(18);
        assertThat(room.photoUrls()).containsExactly("https://img.example/r7/a-hd.jpg", "https://img.example/r7/b.jpg");
        assertThat(t.provider.fetchDetails("not valid!")).isEmpty();   // never forwarded upstream
        t.server.verify();
    }

    // ---- failures ----------------------------------------------------------------------------------

    @Test
    void authFailuresAreNotRetriedAndNeverLeakTheKey() {
        for (HttpStatus status : new HttpStatus[]{HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN}) {
            var t = new LiteApiTestSupport();
            t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(
                    withStatus(status).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"error\":{\"code\":" + status.value() + ",\"message\":\"bad key " + DUMMY_KEY + "\"}}"));
            assertThatThrownBy(() -> t.provider.search(criteria()))
                    .isInstanceOfSatisfying(ProviderException.class, e -> {
                        assertThat(e.getKind()).isEqualTo(Kind.AUTH);
                        assertThat(e.getMessage()).doesNotContain(DUMMY_KEY).doesNotContain("bad key");
                    });
            t.server.verify();                                   // exactly one request: no retry
            assertThat(t.sleeps).isEmpty();
        }
    }

    @Test
    void rateLimitIsRetriedOnceHonouringRetryAfterThenSucceeds() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(
                withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "1")
                        .contentType(MediaType.APPLICATION_JSON).body("{\"code\":429,\"message\":\"Too many requests\"}"));
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(fixture("rates-combined.json")));

        assertThat(t.provider.search(criteria()).listings()).hasSize(1);
        t.server.verify();
        assertThat(t.sleeps).anySatisfy(ms -> assertThat(ms).isBetween(1000L, 2000L));   // Retry-After, capped
    }

    @Test
    void retryBudgetIsExactlyOneRetry() {
        var t = new LiteApiTestSupport();
        t.server.expect(org.springframework.test.web.client.ExpectedCount.times(2), requestTo(BASE + "/hotels/rates"))
                .andRespond(withServerError());
        assertThatThrownBy(() -> t.provider.search(criteria()))
                .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.UPSTREAM_ERROR));
        t.server.verify();                                       // 2 requests, a third would have failed the server
    }

    @Test
    void supplierCommunicationErrorCodeIsRetryable() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(
                json("{\"error\":{\"code\":4011,\"message\":\"suppliers communication error\"}}"));
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(fixture("rates-combined.json")));
        assertThat(t.provider.search(criteria()).listings()).hasSize(1);
    }

    @Test
    void validationErrorsAreNotRetried() {
        for (int code : new int[]{4000, 4002}) {
            var t = new LiteApiTestSupport();
            t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(
                    withStatus(HttpStatus.BAD_REQUEST).contentType(MediaType.APPLICATION_JSON)
                            .body("{\"error\":{\"code\":" + code + ",\"message\":\"bad request\"}}"));
            assertThatThrownBy(() -> t.provider.search(criteria()))
                    .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.REJECTED));
            t.server.verify();
        }
    }

    @Test
    void unknownErrorEnvelopeInHttp200IsAFailureNotAnEmptyDeck() {
        var t = new LiteApiTestSupport();
        t.server.expect(org.springframework.test.web.client.ExpectedCount.times(2), requestTo(BASE + "/hotels/rates")).andRespond(
                json("{\"error\":{\"code\":9999,\"message\":\"something odd\"}}"));
        assertThatThrownBy(() -> t.provider.search(criteria()))
                .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.UPSTREAM_ERROR));
    }

    @Test
    void timeoutIsReportedAndNotRetried() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out");
        });
        assertThatThrownBy(() -> t.provider.search(criteria()))
                .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.TIMEOUT));
        t.server.verify();
    }

    @Test
    void networkFailureIsRetriedOnceThenReported() {
        var t = new LiteApiTestSupport();
        t.server.expect(org.springframework.test.web.client.ExpectedCount.times(2), requestTo(BASE + "/hotels/rates"))
                .andRespond(request -> { throw new java.io.IOException("connection reset"); });
        assertThatThrownBy(() -> t.provider.search(criteria()))
                .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.NETWORK));
        t.server.verify();
    }

    @Test
    void malformedBodiesAreRejected() {
        for (String body : new String[]{"not json", "[]", "{\"data\":\"oops\"}", "{}"}) {
            var t = new LiteApiTestSupport();
            t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(body));
            assertThatThrownBy(() -> t.provider.search(criteria()))
                    .as(body)
                    .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.MALFORMED));
        }
    }

    @Test
    void explicitNonSandboxResponseIsRejected() {
        var t = new LiteApiTestSupport();
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(
                json(fixture("rates-combined.json").replace("\"sandbox\": true", "\"sandbox\": false")));
        assertThatThrownBy(() -> t.provider.search(criteria()))
                .isInstanceOfSatisfying(ProviderException.class, e -> assertThat(e.getKind()).isEqualTo(Kind.NOT_SANDBOX));
    }

    @Test
    void neverCallsBookingOrPaymentEndpoints() {
        var t = new LiteApiTestSupport();
        // The mock server rejects every request that was not explicitly expected. Only these are expected.
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(fixture("rates-combined.json")));
        t.provider.search(criteria());
        t.server.verify();
    }

    // ---- criteria validation -----------------------------------------------------------------------

    @Test
    void rejectsTripsWithoutCoordinatesOrWithPastDatesBeforeAnyHttpCall() {
        var t = new LiteApiTestSupport();
        var c = criteria();
        var noCoords = new TripSearchCriteria(null, null, c.radiusMeters(), c.checkin(), c.checkout(), 4, "EUR", "EE", 40, "Any");
        assertThatThrownBy(() -> t.provider.search(noCoords)).isInstanceOfSatisfying(StayApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("TRIP_LOCATION_MISSING"));
        var past = new TripSearchCriteria(c.latitude(), c.longitude(), c.radiusMeters(),
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-05"), 4, "EUR", "EE", 40, "Any");
        assertThatThrownBy(() -> t.provider.search(past)).isInstanceOfSatisfying(StayApiException.class,
                e -> assertThat(e.getCode()).isEqualTo("TRIP_DATES_PAST"));
        t.server.verify();   // no request was made
    }

    @Test
    void multipleRatesOrSplitRoomsAreNotAccepted() {
        var t = new LiteApiTestSupport();
        String body = """
            {"data":[{"hotelId":"lp9","roomTypes":[{"offerId":"O1","offerRetailRate":{"amount":400,"currency":"EUR"},
              "rates":[{"occupancyNumber":1,"maxOccupancy":2,"retailRate":{"total":[{"amount":200,"currency":"EUR"}]}},
                       {"occupancyNumber":2,"maxOccupancy":2,"retailRate":{"total":[{"amount":200,"currency":"EUR"}]}}]}]}],
             "hotels":[{"id":"lp9","name":"Split Rooms","latitude":28.09,"longitude":-16.73}]}""";
        t.server.expect(requestTo(BASE + "/hotels/rates")).andRespond(json(body));
        assertThat(t.provider.search(criteria()).listings()).isEmpty();
    }

    @SuppressWarnings("unused")
    private static BigDecimal bd(String s) { return new BigDecimal(s); }
}
