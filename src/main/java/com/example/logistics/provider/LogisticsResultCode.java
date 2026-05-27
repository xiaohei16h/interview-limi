package com.example.logistics.provider;

/**
 * Canonical {@code CalcResult.code} values. Use these constants in every provider so codes
 * cannot drift between implementations.
 *
 * <p>To add a new code, declare it here first, then document it in
 * {@code provider/AGENTS.md}.
 */
public final class LogisticsResultCode {

    /** {@code calcShipFee} succeeded; {@code fee} and {@code currencyCode} are populated. */
    public static final String SUCCESS = "0";

    /** Weight/country combination is outside every configured rule for this channel. */
    public static final String NO_RULE_MATCHED = "103";

    /** Provider does not serve the requested destination at all. */
    public static final String UNSUPPORTED_COUNTRY = "104";

    /** Required field missing, channel unknown, or context could not be parsed. */
    public static final String INVALID_INPUT = "120";

    private LogisticsResultCode() {
    }
}
