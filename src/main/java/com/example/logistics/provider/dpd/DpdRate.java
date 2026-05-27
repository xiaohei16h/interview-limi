
package com.example.logistics.provider.dpd;

import java.math.BigDecimal;

public record DpdRate(BigDecimal fee, String currencyCode) {
}
