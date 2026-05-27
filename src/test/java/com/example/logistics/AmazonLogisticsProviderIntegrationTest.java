
package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.TrackNumber;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class AmazonLogisticsProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long AMAZON_LOGISTICS_CHANNEL_ID = 22L;

    @Override
    protected long channelId() {
        return AMAZON_LOGISTICS_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"apiKey\":\"amazon_logistics-demo-key\"}";
    }

    @Override
    protected String invalidAuthJson() {
        // Same shape, wrong value — proves the auth comparison, not the JSON shape.
        return "{\"apiKey\":\"wrong-key\"}";
    }

    // -------------------------------------------------------------------------
    // Carrier-specific tests go below. Examples:
    //   - rate ladders by weight tier (use new CalcContext(channelId, weight, country))
    //   - UNSUPPORTED_COUNTRY (expect code "104" for a destination you don't serve)
    //   - tracking-number format (prefix, length, charset)
    //   - uniqueness across calls
    // -------------------------------------------------------------------------

    @Test
    void allocateTrackNumber_returnsTbaFifteenCharFormat() {
        // AMZL real format: "TBA" + 12 zero-padded digits.
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(AMAZON_LOGISTICS_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).matches("^TBA\\d{12}$");
    }

    @Test
    void allocateTrackNumber_eachCallReturnsNewNumber() {
        TrackNumber first = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(AMAZON_LOGISTICS_CHANNEL_ID),
                TrackNumber.class).getBody();
        TrackNumber second = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(AMAZON_LOGISTICS_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(first.trackNumber()).isNotEqualTo(second.trackNumber());
    }

    @Test
    void calcShipFee_lowWeightBand_returns5_99() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(AMAZON_LOGISTICS_CHANNEL_ID, 300.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("5.99"));
    }

    @Test
    void calcShipFee_midWeightBand_returns11_99() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(AMAZON_LOGISTICS_CHANNEL_ID, 1000.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("11.99"));
    }

    @Test
    void calcShipFee_aboveCarrierLimit_returnsCode103() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(AMAZON_LOGISTICS_CHANNEL_ID, 10_000.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("103");
    }
}
