package com.example.logistics.dto;

import java.math.BigDecimal;

public record CalcResult(boolean success, BigDecimal fee, String currencyCode, String code) {
}
