package com.stay.provider;

import java.math.BigDecimal;
import java.util.List;

/** Provider-neutral hotel content. Any field except externalId/name may be null: never fabricated. */
public record ProviderProperty(
        String externalId,
        String name,
        String locationName,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        String description,
        /** Guest rating on a 0-5 scale (distinct from star class), or null when unknown/out of range. */
        BigDecimal rating,
        Integer reviewCount,
        Integer starRating,
        List<String> imageUrls) {
}
