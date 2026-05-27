
package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.TrackNumber;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class YtoProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long YTO_CHANNEL_ID = 6L;

    @Override
    protected long channelId() {
        return YTO_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"apiKey\":\"yto-demo-key\"}";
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
    void calcShipFee_supportedCountry_returnsSuccess() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(YTO_CHANNEL_ID, 300.0, "CN"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.code()).isEqualTo("0");
    }

    @Test
    void allocateTrackNumber_eachCallReturnsNewNumber() {
        TrackNumber first = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(YTO_CHANNEL_ID),
                TrackNumber.class).getBody();
        TrackNumber second = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(YTO_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(first.trackNumber()).isNotEqualTo(second.trackNumber());
    }
}
