package com.stay.provider;

import java.math.BigDecimal;

/**
 * Whole-party price for the trip's dates from one complete offer. Offer ids are deliberately absent:
 * they are temporary and must never be stored or exposed.
 */
public record ProviderQuote(
        BigDecimal total,
        String currency,
        BigDecimal nightly,
        int nights,
        TaxStatus taxStatus,
        /** Fees payable at the property that are not part of {@code total}; null if none/unknown. */
        BigDecimal extraFees) {

    public enum TaxStatus {
        /** Provider supplied a breakdown and everything is in the total. */
        INCLUDED,
        /** Some fees are payable at the property on top of the total. */
        EXTRA_DUE_AT_PROPERTY,
        /** Provider supplied no breakdown: do not claim the price is all-in. */
        UNKNOWN
    }
}
