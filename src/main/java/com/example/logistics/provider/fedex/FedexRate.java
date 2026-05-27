package com.example.logistics.provider.fedex;

import java.math.BigDecimal;

/**
 * Rate quote payload returned by {@link FedexClient#quoteRate}. Kept narrow on purpose —
 * the provider only needs the price and currency to build a {@code CalcResult}.
 */
public record FedexRate(BigDecimal fee, String currencyCode) {
}
