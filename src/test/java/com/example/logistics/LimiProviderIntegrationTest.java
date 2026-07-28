
package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class LimiProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long LIMI_CHANNEL_ID = 101L;

    @Override
    protected long channelId() {
        return LIMI_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"userToken\":\"limi-demo-user-token\",\"developerToken\":\"limi-demo-developer-token\"}";
    }

    @Override
    protected String invalidAuthJson() {
        return "{\"userToken\":\"wrong-user-token\",\"developerToken\":\"limi-demo-developer-token\"}";
    }

    @Test
    void allocateTrackNumber_returnsFakeFormatNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(LIMI_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).startsWith("LMI");
    }

    @Test
    void allocateLabel_returnsFakeUrl() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(LIMI_CHANNEL_ID),
                TrackNumber.class).getBody();
        ResponseEntity<Label> resp = post("/rpc/logistics/allocateLabel", tn, Label.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().labelUrl()).endsWith(".pdf");
    }

    @Test
    void calcShipFee_servedCountry_returnsFakeRate() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(LIMI_CHANNEL_ID, 800.0, "CN"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("12.34"));
        assertThat(body.currencyCode()).isEqualTo("USD");
    }

    @Test
    void calcShipFee_unsupportedCountry_returnsCode104() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(LIMI_CHANNEL_ID, 800.0, "JP"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("104");
    }
}
