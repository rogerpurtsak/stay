package com.stay.stays;

import com.stay.trips.Trip;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A trip's shared deck filters (issue #57): optional budget per night, optional minimum star class and an order.
 * Applied when the deck is shown, never to Liked or Matches, so votes are unaffected.
 *
 * Rules (no values are ever invented):
 * - minimum stars: a property with an unknown star class does not pass (we cannot claim it meets the bar);
 * - budget: compared with the current nightly price in the display currency. A property without a current price
 *   (quote expired or not yet fetched) is kept, because that is temporary; it is filtered once it is re-quoted;
 * - "cheapest first": ascending by the whole-stay price, properties without a current price last, ties keep deck order.
 */
public record DeckFilters(BigDecimal maxPricePerNight, Integer minStars, Sort sort) {

    public enum Sort { RECOMMENDED, PRICE_ASC }

    public static final DeckFilters NONE = new DeckFilters(null, null, Sort.RECOMMENDED);

    public static DeckFilters of(Trip trip) {
        Sort sort = "PRICE_ASC".equals(trip.getFilterSort()) ? Sort.PRICE_ASC : Sort.RECOMMENDED;
        return new DeckFilters(trip.getFilterMaxPricePerNight(), trip.getFilterMinStars(), sort);
    }

    public boolean isActive() {
        return maxPricePerNight != null || minStars != null || sort != Sort.RECOMMENDED;
    }

    public record Result(List<StayResponse> shown, int hidden) {}

    public Result apply(List<StayResponse> cards, String currency) {
        List<StayResponse> kept = new ArrayList<>(cards.size());
        int hidden = 0;
        for (StayResponse s : cards) {
            if (passes(s, currency)) kept.add(s); else hidden++;
        }
        if (sort == Sort.PRICE_ASC) {
            kept.sort(Comparator.comparing((StayResponse s) -> currentTotal(s, currency),
                    Comparator.nullsLast(Comparator.naturalOrder())));   // List.sort is stable
        }
        return new Result(kept, hidden);
    }

    boolean passes(StayResponse s, String currency) {
        if (minStars != null && (s.starRating() == null || s.starRating() < minStars)) return false;
        if (maxPricePerNight != null) {
            BigDecimal nightly = currentNightly(s, currency);
            if (nightly != null && nightly.compareTo(maxPricePerNight) > 0) return false;
        }
        return true;
    }

    private static boolean current(StayResponse s, String currency) {
        return StayResponse.QuoteStatus.CURRENT.name().equals(s.quoteStatus())
                && (s.currency() == null || s.currency().equalsIgnoreCase(currency));
    }

    private static BigDecimal currentNightly(StayResponse s, String currency) {
        return current(s, currency) ? s.priceFrom() : null;
    }

    private static BigDecimal currentTotal(StayResponse s, String currency) {
        if (!current(s, currency)) return null;
        return s.priceTotal() != null ? s.priceTotal() : s.priceFrom();
    }
}
