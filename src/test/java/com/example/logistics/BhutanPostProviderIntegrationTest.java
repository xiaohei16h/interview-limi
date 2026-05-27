
package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.TrackNumber;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class BhutanPostProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long BHUTAN_POST_CHANNEL_ID = 74L;

    @Override
    protected long channelId() {
        return BHUTAN_POST_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"appKey\":\"bhutan_post-demo-key\",\"appSecret\":\"bhutan_post-demo-secret\"}";
    }

    @Override
    protected String invalidAuthJson() {
        return "{\"appKey\":\"bhutan_post-demo-key\",\"appSecret\":\"wrong-secret\"}";
    }

    @Test
    void allocateTrackNumber_returnsSeededPoolNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(BHUTAN_POST_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).startsWith("BT");
    }

    @Test
    void calcShipFee_lowWeightBand_matchesSeededRule() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(BHUTAN_POST_CHANNEL_ID, 300.0, "BT"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("8.50"));
        assertThat(body.currencyCode()).isEqualTo("USD");
    }

    @Test
    void calcShipFee_midWeightBand_matchesSeededRule() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(BHUTAN_POST_CHANNEL_ID, 1000.0, "BT"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("15.00"));
    }

    @Test
    void calcShipFee_weightAboveAllBands_returnsCode103() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(BHUTAN_POST_CHANNEL_ID, 50_000.0, "BT"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("103");
    }
}
