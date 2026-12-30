package com.stay.provider;

import java.util.Optional;

public interface AccommodationProvider {

    StaySource source();

    /** @throws ProviderException when the provider cannot answer. Never falls back to other data. */
    SearchResult search(TripSearchCriteria criteria);

    /** Lazy, single-property content lookup (descriptions, extra photos). Empty if unsupported/unknown. */
    default Optional<ProviderProperty> fetchDetails(String externalId) {
        return Optional.empty();
    }
}
