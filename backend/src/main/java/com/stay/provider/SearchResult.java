package com.stay.provider;

import java.time.Instant;
import java.util.List;

/** Provider listings in provider order, fetched at {@code fetchedAt}. An empty list is a valid "no availability". */
public record SearchResult(StaySource source, List<ProviderListing> listings, Instant fetchedAt) {
}
