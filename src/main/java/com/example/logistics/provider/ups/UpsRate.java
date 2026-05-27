
package com.example.logistics.provider.ups;

import java.math.BigDecimal;

public record UpsRate(BigDecimal fee, String currencyCode) {
}
