package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.TrackNumber;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ChinaPost was the last carrier without a BaseProviderRpcTest extension — every other
 * carrier inherits the 8 contract checks (allocate, label, checkAuth ✓/✗/malformed,
 * calcShipFee missing-channelId/null-weight/null-country) for free. ChinaPost only had
 * indirect coverage via {@code DefaultLogisticsServiceTest}; the per-provider RPC
 * primitives weren't pinned at the same level as the rest of the registry.
 *
 * <p>Pattern A pool format: {@code CN0001..CN0005} are pre-seeded by
 * {@code ChinaPostProvider#bootstrapDemoData}. Fee rules: US 0-500g=$8.50, US 500-2000g=$15.00,
 * GB 0-500g=$12.00. Anything outside these bands or countries returns NO_RULE_MATCHED (103).
 */
class ChinaPostProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long CHINA_POST_CHANNEL_ID = 1L;

    @Override
    protected long channelId() {
        return CHINA_POST_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"appKey\":\"demo\",\"appSecret\":\"s3cret\"}";
    }

    @Override
    protected String invalidAuthJson() {
        // Same appKey, wrong secret — proves the auth comparison reads both keys.
        return "{\"appKey\":\"demo\",\"appSecret\":\"wrong\"}";
    }

    @Test
    void allocateTrackNumber_returnsSeededPoolNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(CHINA_POST_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).startsWith("CN");
    }

    @Test
    void calcShipFee_us_lowWeightBand_returns850() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(CHINA_POST_CHANNEL_ID, 300.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("8.50"));
        assertThat(body.currencyCode()).isEqualTo("USD");
    }

    @Test
    void calcShipFee_us_midWeightBand_returns1500() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(CHINA_POST_CHANNEL_ID, 1000.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("15.00"));
    }

    @Test
    void calcShipFee_gb_lowWeightBand_returns1200() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(CHINA_POST_CHANNEL_ID, 300.0, "GB"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("12.00"));
    }

    @Test
    void calcShipFee_aboveAllBands_returnsCode103() {
        // No fee-rule covers >2000g for ChinaPost — NO_RULE_MATCHED is the right code.
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(CHINA_POST_CHANNEL_ID, 50_000.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("103");
    }

    @Test
    void calcShipFee_unseededCountry_returnsCode103() {
        // No fee-rule for DE — also returns NO_RULE_MATCHED (ChinaPost has no
        // SUPPORTED_COUNTRIES short-circuit, so it always falls through to the
        // rule-table lookup, which misses for un-seeded countries).
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(CHINA_POST_CHANNEL_ID, 300.0, "DE"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("103");
    }
}
