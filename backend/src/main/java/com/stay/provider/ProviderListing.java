package com.stay.provider;

/** A property with its (nullable) quote for the searched trip. */
public record ProviderListing(ProviderProperty property, ProviderQuote quote) {
}
