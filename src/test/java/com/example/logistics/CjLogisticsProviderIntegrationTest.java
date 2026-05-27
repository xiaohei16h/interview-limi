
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

class CjLogisticsProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long CJ_LOGISTICS_CHANNEL_ID = 26L;

    @Override
    protected long channelId() {
        return CJ_LOGISTICS_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"apiKey\":\"cj_logistics-demo-key\"}";
    }

    @Override
    protected String invalidAuthJson() {
        return "{\"apiKey\":\"wrong-key\"}";
    }

    @Test
    void allocateTrackNumber_returnsFakeFormatNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(CJ_LOGISTICS_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).startsWith("CJ");
    }

    @Test
    void allocateLabel_returnsFakeUrl() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(CJ_LOGISTICS_CHANNEL_ID),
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
                new CalcContext(CJ_LOGISTICS_CHANNEL_ID, 800.0, "KR"),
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
                new CalcContext(CJ_LOGISTICS_CHANNEL_ID, 800.0, "BR"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("104");
    }
}
