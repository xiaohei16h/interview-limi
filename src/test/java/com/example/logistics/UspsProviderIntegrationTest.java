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
 * Verifies the router dispatches to {@code UspsProvider} when channelId=2.
 * Inherits four contract tests from {@link BaseProviderRpcTest} and adds USPS-specific
 * checks (tracking format, flat-rate weight tiers, US-domestic-only).
 */
class UspsProviderIntegrationTest extends BaseProviderRpcTest {

    private static final long USPS_CHANNEL_ID = 2L;
    private static final String USPS_TRACKING_PREFIX = "94001118995640";

    @Override
    protected long channelId() {
        return USPS_CHANNEL_ID;
    }

    @Override
    protected String validAuthJson() {
        return "{\"apiKey\":\"usps-key-xyz\"}";
    }

    @Override
    protected String invalidAuthJson() {
        return "{\"apiKey\":\"wrong-key\"}";
    }

    @Test
    void allocateTrackNumber_generatesUspsFormatNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(USPS_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).startsWith(USPS_TRACKING_PREFIX);
        assertThat(tn.trackNumber()).hasSize(USPS_TRACKING_PREFIX.length() + 8);
    }

    @Test
    void allocateTrackNumber_eachCallReturnsNewNumber() {
        TrackNumber first = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(USPS_CHANNEL_ID),
                TrackNumber.class).getBody();
        TrackNumber second = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(USPS_CHANNEL_ID),
                TrackNumber.class).getBody();
        assertThat(first.trackNumber()).isNotEqualTo(second.trackNumber());
    }

    @Test
    void allocateLabel_usesUspsDomainAndZplExtension() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(USPS_CHANNEL_ID),
                TrackNumber.class).getBody();
        ResponseEntity<Label> resp = post("/rpc/logistics/allocateLabel", tn, Label.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().labelUrl())
                .startsWith("https://tools.usps.com/labels/")
                .endsWith(".zpl");
    }

    @Test
    void calcShipFee_under1lb_returnsFlatRate720() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(USPS_CHANNEL_ID, 300.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.code()).isEqualTo("0");
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("7.20"));
        assertThat(body.currencyCode()).isEqualTo("USD");
    }

    @Test
    void calcShipFee_over1lb_returnsHigherFlatRate1350() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(USPS_CHANNEL_ID, 1000.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("13.50"));
    }

    @Test
    void calcShipFee_internationalCountry_returnsCode104() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(USPS_CHANNEL_ID, 300.0, "GB"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("104");
    }
}
