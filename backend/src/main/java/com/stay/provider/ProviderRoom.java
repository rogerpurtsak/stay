package com.stay.provider;

import java.util.List;

/** One room type of a hotel as described by the provider (content only: no prices). */
public record ProviderRoom(
        String id,
        String name,
        String description,
        Integer sizeSqm,
        Integer maxOccupancy,
        /** Human-readable, e.g. "2 × Twin bed". */
        List<String> beds,
        List<String> photoUrls) {
}
