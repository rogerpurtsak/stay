package com.stay.stays;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeckFiltersTest {

    private static StayResponse stay(String name, String nightly, Integer stars, String status, String currency) {
        BigDecimal n = nightly == null ? null : new BigDecimal(nightly);
        return new StayResponse(UUID.randomUUID(), name, "x", null, null, n, null, null, null, List.of(), List.of(),
                "LITEAPI_SANDBOX", currency, n == null ? null : n.multiply(BigDecimal.valueOf(3)), null, status, 3, null, null,
                null, stars, null, false, 2, null, null, null, null, null, null, null);
    }

    private static List<String> names(DeckFilters.Result r) {
        return r.shown().stream().map(StayResponse::name).toList();
    }

    @Test
    void noFiltersKeepsEverythingInDeckOrder() {
        var cards = List.of(stay("b", "200", null, "CURRENT", "EUR"), stay("a", "50", 3, "CURRENT", "EUR"));
        var r = DeckFilters.NONE.apply(cards, "EUR");
        assertThat(names(r)).containsExactly("b", "a");
        assertThat(r.hidden()).isZero();
        assertThat(DeckFilters.NONE.isActive()).isFalse();
    }

    @Test
    void perPersonPriceIsTheWholeStayOverNightsAndGuests() {
        // helper: 3 nights, 2 guests, total = nightly x 3
        assertThat(stay("x", "100", null, "CURRENT", "EUR").pricePerPersonNight()).isEqualByComparingTo("50.00");
        assertThat(stay("x", "33.33", null, "CURRENT", "EUR").pricePerPersonNight()).isEqualByComparingTo("16.67");
        assertThat(stay("x", null, null, "EXPIRED", null).pricePerPersonNight()).isNull();
    }

    @Test
    void budgetRangeUsesOnlyACurrentPerPersonPriceInTheDisplayCurrency() {
        var f = new DeckFilters(new BigDecimal("40"), new BigDecimal("50"), null, DeckFilters.Sort.RECOMMENDED);
        var cards = List.of(
                stay("below", "79.98", null, "CURRENT", "EUR"),        // 39.99 pp
                stay("low", "80", null, "CURRENT", "EUR"),             // 40 pp: bounds are inclusive
                stay("high", "100", null, "CURRENT", "EUR"),           // 50 pp
                stay("above", "100.04", null, "CURRENT", "EUR"),       // 50.02 pp
                stay("expired", null, null, "EXPIRED", null),          // price unknown for now: kept
                stay("otherCurrency", "500", null, "CURRENT", "USD")); // not comparable: kept, never converted
        var r = f.apply(cards, "EUR");
        assertThat(names(r)).containsExactly("low", "high", "expired", "otherCurrency");
        assertThat(r.hidden()).isEqualTo(2);

        var onlyMax = new DeckFilters(null, new BigDecimal("50"), null, DeckFilters.Sort.RECOMMENDED);
        assertThat(names(onlyMax.apply(cards, "EUR"))).containsExactly("below", "low", "high", "expired", "otherCurrency");
    }

    @Test
    void minimumStarsNeverAssumesAnUnknownClass() {
        var f = new DeckFilters(null, null, 4, DeckFilters.Sort.RECOMMENDED);
        var r = f.apply(List.of(stay("five", "1", 5, "CURRENT", "EUR"), stay("four", "1", 4, "CURRENT", "EUR"),
                stay("three", "1", 3, "CURRENT", "EUR"), stay("unknown", "1", null, "CURRENT", "EUR")), "EUR");
        assertThat(names(r)).containsExactly("five", "four");
        assertThat(r.hidden()).isEqualTo(2);
    }

    @Test
    void cheapestFirstIsStableAndPutsUnknownPricesLast() {
        var f = new DeckFilters(null, null, null, DeckFilters.Sort.PRICE_ASC);
        var r = f.apply(List.of(stay("unknown", null, null, "EXPIRED", null), stay("b120", "120", null, "CURRENT", "EUR"),
                stay("a80", "80", null, "CURRENT", "EUR"), stay("c80", "80", null, "CURRENT", "EUR")), "EUR");
        assertThat(names(r)).containsExactly("a80", "c80", "b120", "unknown");
        assertThat(f.isActive()).isTrue();
    }
}
