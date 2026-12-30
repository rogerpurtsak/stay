package com.stay.provider.liteapi;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stay.provider.ProviderProperty;
import com.stay.provider.ProviderQuote;
import com.stay.provider.TripSearchCriteria;
import com.stay.provider.liteapi.LiteApiDtos.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.stay.provider.liteapi.LiteApiTestSupport.criteria;
import static org.assertj.core.api.Assertions.assertThat;

class LiteApiMapperTest {

    private static final ObjectMapper M = new ObjectMapper();

    private static HotelRates hotel(String json) throws Exception {
        return M.readValue(json, HotelRates.class);
    }

    private static String offer(String id, String offerTotal, String rateTotal, String currency, int maxOcc) {
        return """
            {"offerId":%s,%s"rates":[{"occupancyNumber":1,"maxOccupancy":%d,"retailRate":{"total":[%s]}}]}"""
                .formatted(id == null ? "null" : "\"" + id + "\"",
                        offerTotal == null ? "" : "\"offerRetailRate\":{\"amount\":" + offerTotal + ",\"currency\":\"" + currency + "\"},",
                        maxOcc,
                        rateTotal == null ? "" : "{\"amount\":" + rateTotal + ",\"currency\":\"" + currency + "\"}");
    }

    private static Optional<ProviderQuote> quote(String... offers) throws Exception {
        return LiteApiMapper.cheapestOffer(
                hotel("{\"hotelId\":\"h1\",\"roomTypes\":[" + String.join(",", offers) + "]}"), criteria());
    }

    @Test
    void picksCheapestCompleteOfferWithoutSumming() throws Exception {
        ProviderQuote q = quote(offer("a", "900", "900", "EUR", 4), offer("b", "450", "450", "EUR", 4)).orElseThrow();
        assertThat(q.total()).isEqualByComparingTo("450.00");
        assertThat(q.nightly()).isEqualByComparingTo("75.00");   // 450 / 6 nights
        assertThat(q.nights()).isEqualTo(6);
    }

    @Test
    void nightlyIsRoundedForDisplayOnly() throws Exception {
        ProviderQuote q = quote(offer("a", "100", "100", "EUR", 4)).orElseThrow();   // 100/6 = 16.666…
        assertThat(q.total()).isEqualByComparingTo("100.00");
        assertThat(q.nightly()).isEqualByComparingTo("16.67");
    }

    @Test
    void fallsBackToSingleRoomTotalWhenOfferRateMissing() throws Exception {
        assertThat(quote(offer("a", null, "320", "EUR", 4)).orElseThrow().total()).isEqualByComparingTo("320");
    }

    @Test
    void rejectsInvalidOffers() throws Exception {
        assertThat(quote(offer(null, "300", "300", "EUR", 4))).as("no offer id").isEmpty();
        assertThat(quote(offer("a", "0", "0", "EUR", 4))).as("zero").isEmpty();
        assertThat(quote(offer("a", "-5", "-5", "EUR", 4))).as("negative").isEmpty();
        assertThat(quote(offer("a", "300", "300", "USD", 4))).as("currency mismatch, no conversion").isEmpty();
        assertThat(quote(offer("a", "300", "300", "EUR", 3))).as("room smaller than party").isEmpty();
        assertThat(quote(offer("a", null, null, "EUR", 4))).as("no price").isEmpty();
    }

    @Test
    void skipsInvalidOfferButKeepsValidOne() throws Exception {
        ProviderQuote q = quote(offer("a", "100", "100", "USD", 4), offer("b", "700", "700", "EUR", 4)).orElseThrow();
        assertThat(q.total()).isEqualByComparingTo("700");
    }

    @Test
    void taxStatusNeverClaimsAllInWhenUnknown() throws Exception {
        assertThat(quote(offer("a", "300", "300", "EUR", 4)).orElseThrow().taxStatus())
                .isEqualTo(ProviderQuote.TaxStatus.UNKNOWN);
        String withFees = """
            {"offerId":"a","offerRetailRate":{"amount":300,"currency":"EUR"},"rates":[{"maxOccupancy":4,"retailRate":{
             "total":[{"amount":300,"currency":"EUR"}],
             "taxesAndFees":[{"included":true,"amount":20,"currency":"EUR"}]}}]}""";
        assertThat(quote(withFees).orElseThrow().taxStatus()).isEqualTo(ProviderQuote.TaxStatus.INCLUDED);
        String extra = withFees.replace("\"included\":true", "\"included\":false");
        ProviderQuote q = quote(extra).orElseThrow();
        assertThat(q.taxStatus()).isEqualTo(ProviderQuote.TaxStatus.EXTRA_DUE_AT_PROPERTY);
        assertThat(q.extraFees()).isEqualByComparingTo("20.00");
    }

    @Test
    void bigDecimalArithmeticIsExact() throws Exception {
        ProviderQuote q = quote(offer("a", "1234.565", "1234.565", "EUR", 4)).orElseThrow();
        assertThat(q.total()).isEqualByComparingTo("1234.57");
    }

    @Test
    void oneNightMinimum() throws Exception {
        var c = criteria();
        var oneNight = new TripSearchCriteria(c.latitude(), c.longitude(), c.radiusMeters(), c.checkin(),
                c.checkin().plusDays(1), 4, "EUR", "EE", 40, null);
        var h = hotel("{\"hotelId\":\"h\",\"roomTypes\":[" + offer("a", "88", "88", "EUR", 4) + "]}");
        ProviderQuote q = LiteApiMapper.cheapestOffer(h, oneNight).orElseThrow();
        assertThat(q.nights()).isEqualTo(1);
        assertThat(q.nightly()).isEqualByComparingTo("88");
    }

    // ---- content -------------------------------------------------------------------------------------

    private static HotelContent content(String json) throws Exception {
        return M.readValue(json, HotelContent.class);
    }

    @Test
    void ratingScaleIsZeroToTenElseUnknown() {
        assertThat(LiteApiMapper.rating(new BigDecimal("8.5"))).isEqualByComparingTo("8.5");   // observed in the sandbox
        assertThat(LiteApiMapper.rating(new BigDecimal("4.37"))).isEqualByComparingTo("4.4");
        assertThat(LiteApiMapper.rating(new BigDecimal("10.5"))).isNull();
        assertThat(LiteApiMapper.rating(BigDecimal.ZERO)).isNull();
        assertThat(LiteApiMapper.rating(null)).isNull();
    }

    @Test
    void mapsNullableFieldsWithoutFabrication() throws Exception {
        ProviderProperty p = LiteApiMapper.toProperty(
                content("{\"id\":\"lp1\",\"name\":\"Bare\",\"latitude\":10.5,\"longitude\":20.5}"), 5);
        assertThat(p.description()).isNull();
        assertThat(p.rating()).isNull();
        assertThat(p.reviewCount()).isNull();
        assertThat(p.starRating()).isNull();
        assertThat(p.imageUrls()).isEmpty();
        assertThat(p.locationName()).isEmpty();
    }

    @Test
    void rejectsContentWithoutIdentityNameOrCoordinates() throws Exception {
        assertThat(LiteApiMapper.toProperty(content("{\"name\":\"x\",\"latitude\":1,\"longitude\":1}"), 5)).isNull();
        assertThat(LiteApiMapper.toProperty(content("{\"id\":\"a b\",\"name\":\"x\",\"latitude\":1,\"longitude\":1}"), 5)).isNull();
        assertThat(LiteApiMapper.toProperty(content("{\"id\":\"a\",\"latitude\":1,\"longitude\":1}"), 5)).isNull();
        assertThat(LiteApiMapper.toProperty(content("{\"id\":\"a\",\"name\":\"x\"}"), 5)).isNull();
        assertThat(LiteApiMapper.toProperty(content("{\"id\":\"a\",\"name\":\"x\",\"latitude\":95,\"longitude\":1}"), 5)).isNull();
    }

    @Test
    void imagesAreHttpsDedupedAndCapped() throws Exception {
        var h = content("""
            {"id":"a","name":"n","latitude":1,"longitude":1,
             "main_photo":"https://i/1.jpg","thumbnail":"https://i/1.jpg",
             "hotelImages":[{"url":"https://i/2.jpg","order":2},{"url":"https://i/3.jpg","order":3},
                            {"url":"https://i/4.jpg","order":4},{"url":"ftp://i/5.jpg","order":5},
                            {"url":"https://i/6.jpg","order":6},{"url":"https://i/7.jpg","order":7}]}""");
        assertThat(LiteApiMapper.images(h, 5)).containsExactly(
                "https://i/2.jpg", "https://i/3.jpg", "https://i/4.jpg", "https://i/6.jpg", "https://i/7.jpg");
    }

    @Test
    void descriptionHtmlIsStrippedAndBounded() {
        assertThat(LiteApiMapper.cleanDescription("<p>A&nbsp;<b>nice</b> place &amp; view</p>")).isEqualTo("A nice place & view");
        assertThat(LiteApiMapper.cleanDescription("<p> </p>")).isNull();
        assertThat(LiteApiMapper.cleanDescription("word ".repeat(1000)).length()).isLessThanOrEqualTo(1501);
        assertThat(LiteApiMapper.cleanDescription(null)).isNull();
    }
}
