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

/**
 * Verifies the router dispatches to {@code FedexProvider} when channelId=4, and exercises
 * the FedEx-specific behaviour that {@link BaseProviderRpcTest} doesn't cover (rate quoting,
 * served vs. unsupported country, label URL shape, tracking format).
 *
 * <p>Tests rely on {@code FedexFakeClient} being active — {@code application-test.yml}
 * sets {@code logistics.fedex.client=fake}.
 */
class FedexProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long FEDEX_CHANNEL_ID = 4L;

    @Override
    protected long channelId() {
        return FEDEX_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"apiKey\":\"fedex-demo-key\"}";
    }

    @Override
    protected String invalidAuthJson() {
        return "{\"apiKey\":\"wrong-key\"}";
    }

    @Test
    void allocateTrackNumber_returnsFedexFormatNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(FEDEX_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).startsWith("FX");
    }

    @Test
    void allocateLabel_returnsFedexUrl() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(FEDEX_CHANNEL_ID),
                TrackNumber.class).getBody();
        ResponseEntity<Label> resp = post("/rpc/logistics/allocateLabel", tn, Label.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().labelUrl())
                .startsWith("https://api.fedex.example.local/labels/")
                .endsWith(".pdf");
    }

    @Test
    void calcShipFee_servedCountry_returnsFakeRate() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(FEDEX_CHANNEL_ID, 800.0, "CN"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.code()).isEqualTo("0");
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("24.50"));
        assertThat(body.currencyCode()).isEqualTo("USD");
    }

    @Test
    void calcShipFee_unsupportedCountry_returnsCode104() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(FEDEX_CHANNEL_ID, 800.0, "BR"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("104");
    }

    @Test
    void calcShipFee_missingWeight_returnsCode120() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(FEDEX_CHANNEL_ID, null, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("120");
    }

    @Test
    void calcShipFee_lowercaseCountry_isNormalised() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(FEDEX_CHANNEL_ID, 300.0, "jp"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.code()).isEqualTo("0");
    }
}
