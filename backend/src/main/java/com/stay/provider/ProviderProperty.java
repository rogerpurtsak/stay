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
        /** Guest rating on the provider's own scale (LiteAPI: 0-10; seeded mock data: 0-5), or null. Not the star class. */
        BigDecimal rating,
        Integer reviewCount,
        Integer starRating,
        List<String> imageUrls,
        /** Room types with photos/beds, only present on a detail lookup. */
        List<ProviderRoom> rooms) {

    public ProviderProperty(String externalId, String name, String locationName, String address,
                            BigDecimal latitude, BigDecimal longitude, String description, BigDecimal rating,
                            Integer reviewCount, Integer starRating, List<String> imageUrls) {
        this(externalId, name, locationName, address, latitude, longitude, description, rating,
                reviewCount, starRating, imageUrls, List.of());
    }
}
