
package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.TrackNumber;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PosteItalianeProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long POSTE_ITALIANE_CHANNEL_ID = 40L;

    @Override
    protected long channelId() {
        return POSTE_ITALIANE_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"appKey\":\"poste_italiane-demo-key\",\"appSecret\":\"poste_italiane-demo-secret\"}";
    }

    @Override
    protected String invalidAuthJson() {
        return "{\"appKey\":\"poste_italiane-demo-key\",\"appSecret\":\"wrong-secret\"}";
    }

    @Test
    void allocateTrackNumber_returnsSeededPoolNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(POSTE_ITALIANE_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).startsWith("IT");
    }

    @Test
    void calcShipFee_lowWeightBand_matchesSeededRule() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(POSTE_ITALIANE_CHANNEL_ID, 300.0, "IT"),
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
                new CalcContext(POSTE_ITALIANE_CHANNEL_ID, 1000.0, "IT"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("15.00"));
    }

    @Test
    void calcShipFee_weightAboveAllBands_returnsCode103() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(POSTE_ITALIANE_CHANNEL_ID, 50_000.0, "IT"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("103");
    }
}
