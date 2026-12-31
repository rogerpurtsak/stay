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
    boolean bookingAvailable,
    // --- what the price is for: the offered room for this trip's party (null when unknown) ---
    Integer guests,
    String roomName,
    String boardName,
    Boolean refundable,
    String roomDescription,
    List<String> beds,
    Integer roomSizeSqm,
    List<String> roomImageUrls
) {
    public enum QuoteStatus { CURRENT, EXPIRED, UNAVAILABLE, NONE }

    /**
     * What the stay costs each traveller per night: the whole-stay price / nights / the trip's guests (falls back to
     * the nightly price / guests). Null without a current price. This is what the budget filter compares.
     */
    @com.fasterxml.jackson.annotation.JsonProperty("pricePerPersonNight")
    public BigDecimal pricePerPersonNight() {
        if (!QuoteStatus.CURRENT.name().equals(quoteStatus)) return null;
        int people = guests != null && guests > 0 ? guests : 1;
        BigDecimal perNight;
        if (priceTotal != null && nights != null && nights > 0) {
            perNight = priceTotal.divide(BigDecimal.valueOf(nights), 6, java.math.RoundingMode.HALF_UP);
        } else if (priceFrom != null) {
            perNight = priceFrom;
        } else {
            return null;
        }
        return perNight.divide(BigDecimal.valueOf(people), 2, java.math.RoundingMode.HALF_UP);
    }

    public static StayResponse of(Stay stay, QuoteView quote, boolean bookingAvailable,
                                  com.stay.provider.ProviderRoom roomContent, int guests) {
        List<String> tags = stay.getVibeTags() == null || stay.getVibeTags().isBlank()
            ? List.of()
            : List.of(stay.getVibeTags().split(","));

        List<String> images = stay.getImages().stream()
            .map(StayImage::getImageUrl)
            .toList();

        boolean current = quote.status() == QuoteStatus.CURRENT;
        var offer = current ? quote.room() : null;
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
            bookingAvailable && stay.getBookingUrl() != null,
            guests,
            offer != null ? offer.name() : null,
            offer != null ? offer.boardName() : null,
            offer != null ? offer.refundable() : null,
            roomContent != null ? roomContent.description() : null,
            roomContent != null ? roomContent.beds() : List.of(),
            roomContent != null ? roomContent.sizeSqm() : null,
            roomContent != null ? roomContent.photoUrls() : List.of()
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
        BigDecimal extraFees,
        com.stay.provider.ProviderQuote.RoomOffer room) {

        public static QuoteView none(QuoteStatus status, Integer nights, Instant checkedAt) {
            return new QuoteView(status, null, null, null, nights, checkedAt, null, null, null);
        }
    }
}
