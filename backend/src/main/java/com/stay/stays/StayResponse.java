package com.stay.stays;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Card/detail DTO. The first block is the original contract; the rest is additive and nullable.
 * Price fields come from a short-lived, trip-specific quote, never from a global per-property price.
 * {@code priceFrom} is the nightly estimate (total / nights); {@code priceTotal} is the whole party's price
 * for the trip's dates in {@code currency}.
 */
public record StayResponse(
    UUID id,
    String name,
    String locationName,
    BigDecimal latitude,
    BigDecimal longitude,
    BigDecimal priceFrom,
    BigDecimal rating,
    String description,
    String bookingUrl,
    List<String> vibeTags,
    List<String> imageUrls,
    // --- additive ---
    String source,
    String currency,
    BigDecimal priceTotal,
    Instant priceCheckedAt,
    String quoteStatus,
    Integer nights,
    String taxStatus,
    BigDecimal extraFeesTotal,
    Integer reviewCount,
    Integer starRating,
    String address,
    boolean bookingAvailable
) {
    public enum QuoteStatus { CURRENT, EXPIRED, UNAVAILABLE, NONE }

    public static StayResponse of(Stay stay, QuoteView quote, boolean bookingAvailable) {
        List<String> tags = stay.getVibeTags() == null || stay.getVibeTags().isBlank()
            ? List.of()
            : List.of(stay.getVibeTags().split(","));

        List<String> images = stay.getImages().stream()
            .map(StayImage::getImageUrl)
            .toList();

        boolean current = quote.status() == QuoteStatus.CURRENT;
        return new StayResponse(
            stay.getId(),
            stay.getName(),
            stay.getLocationName(),
            stay.getLatitude(),
            stay.getLongitude(),
            current ? quote.nightly() : null,
            stay.getRating(),
            stay.getDescription(),
            bookingAvailable ? stay.getBookingUrl() : null,
            tags,
            images,
            stay.getSource(),
            current ? quote.currency() : null,
            current ? quote.total() : null,
            quote.checkedAt(),
            quote.status().name(),
            quote.nights(),
            current && quote.taxStatus() != null ? quote.taxStatus().name() : null,
            current ? quote.extraFees() : null,
            stay.getReviewCount(),
            stay.getStarRating(),
            stay.getAddress(),
            bookingAvailable && stay.getBookingUrl() != null
        );
    }

    /** Resolved quote state for one stay in one trip. */
    public record QuoteView(
        QuoteStatus status,
        BigDecimal total,
        BigDecimal nightly,
        String currency,
        Integer nights,
        Instant checkedAt,
        com.stay.provider.ProviderQuote.TaxStatus taxStatus,
        BigDecimal extraFees) {

        public static QuoteView none(QuoteStatus status, Integer nights, Instant checkedAt) {
            return new QuoteView(status, null, null, null, nights, checkedAt, null, null);
        }
    }
}
