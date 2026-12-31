package com.stay.stays;

import com.stay.trips.Trip;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A trip's shared deck filters (issue #57): an optional budget range per person per night, an optional minimum star
 * class and an order. Applied when the deck is shown, never to Liked or Matches, so votes are unaffected.
 *
 * Rules (no values are ever invented):
 * - minimum stars: a property with an unknown star class does not pass (we cannot claim it meets the bar);
 * - budget: compared with {@link StayResponse#pricePerPersonNight()} in the display currency. A property without a
 *   current price (quote expired or not yet fetched) is kept, because that is temporary; it is filtered once re-quoted;
 * - "cheapest first": ascending by the whole-stay price, properties without a current price last, ties keep deck order.
 */
public record DeckFilters(BigDecimal minPricePerPerson, BigDecimal maxPricePerPerson, Integer minStars, Sort sort) {

    public enum Sort { RECOMMENDED, PRICE_ASC }

    public static final DeckFilters NONE = new DeckFilters(null, null, null, Sort.RECOMMENDED);

    public static DeckFilters of(Trip trip) {
        Sort sort = "PRICE_ASC".equals(trip.getFilterSort()) ? Sort.PRICE_ASC : Sort.RECOMMENDED;
        return new DeckFilters(trip.getFilterMinPricePerPerson(), trip.getFilterMaxPricePerPerson(),
                trip.getFilterMinStars(), sort);
    }

    public boolean isActive() {
        return minPricePerPerson != null || maxPricePerPerson != null || minStars != null || sort != Sort.RECOMMENDED;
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
        if (minPricePerPerson != null || maxPricePerPerson != null) {
            BigDecimal pp = perPerson(s, currency);
            if (pp != null) {
                if (minPricePerPerson != null && pp.compareTo(minPricePerPerson) < 0) return false;
                if (maxPricePerPerson != null && pp.compareTo(maxPricePerPerson) > 0) return false;
            }
        }
        return true;
    }

    /** The per-person nightly price when it is current and in the display currency, else null. */
    static BigDecimal perPerson(StayResponse s, String currency) {
        return current(s, currency) ? s.pricePerPersonNight() : null;
    }

    private static boolean current(StayResponse s, String currency) {
        return StayResponse.QuoteStatus.CURRENT.name().equals(s.quoteStatus())
                && (s.currency() == null || s.currency().equalsIgnoreCase(currency));
    }

    private static BigDecimal currentTotal(StayResponse s, String currency) {
        if (!current(s, currency)) return null;
        return s.priceTotal() != null ? s.priceTotal() : s.priceFrom();
    }
}
