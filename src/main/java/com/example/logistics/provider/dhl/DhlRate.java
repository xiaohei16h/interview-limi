package com.example.logistics.provider.dhl;

import java.math.BigDecimal;

/**
 * Rate quote payload returned by {@link DhlClient#quoteRate}. Kept narrow on purpose —
 * the provider only needs the price and currency to build a {@code CalcResult}.
 */
public record DhlRate(BigDecimal fee, String currencyCode) {
}
