package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.controller.LogisticsController.CheckAuthRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Shared RPC contract harness for per-provider integration tests. Subclass and supply
 * three primitives — {@link #channelId()}, {@link #validAuthJson()}, {@link #invalidAuthJson()}
 * — and the suite enforces the basics every provider must satisfy:
 *
 * <ul>
 *   <li>allocateTrackNumber returns a non-blank tracking number for the channel.</li>
 *   <li>allocateLabel for that number returns a non-blank label URL via the router's
 *       channel-resolution path (proves the {@code track_number_pool} contract holds).</li>
 *   <li>checkAuth distinguishes the provider's valid and invalid credentials.</li>
 *   <li>calcShipFee returns {@code code=120} (INVALID_INPUT) for a context missing channelId.</li>
 * </ul>
 *
 * <p>Provider-specific behavior (rate tables, format checks, country support, etc.) goes in
 * the subclass as additional {@code @Test} methods. See {@code UspsProviderIntegrationTest}
 * and {@code DhlProviderIntegrationTest} for examples.
 *
 * <p>Existing legacy tests that do not yet implement these hooks can keep extending
 * {@link AbstractProviderIntegrationTest} directly — the contract harness is opt-in.
 */
public abstract class BaseProviderRpcTest extends AbstractProviderIntegrationTest {

    /** Channel ID this provider seeds (e.g. via {@code defaultChannels()}). */
    protected abstract long channelId();

    /** A JSON literal that {@code checkAuth} should accept for this provider's seed channel. */
    protected abstract String validAuthJson();

    /** A JSON literal that {@code checkAuth} should reject (wrong creds, valid JSON shape). */
    protected abstract String invalidAuthJson();

    @Test
    void contract_allocateTrackNumber_returnsNonBlankNumber() {
        ResponseEntity<TrackNumber> resp = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(channelId()),
                TrackNumber.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().trackNumber()).isNotBlank();
    }

    @Test
    void contract_allocateLabel_resolvesAllocatedNumber() {
        TrackNumber tn = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(channelId()),
                TrackNumber.class).getBody();
        assertThat(tn).isNotNull();

        ResponseEntity<Label> labelResp = post("/rpc/logistics/allocateLabel", tn, Label.class);
        assertThat(labelResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(labelResp.getBody()).isNotNull();
        assertThat(labelResp.getBody().labelUrl()).isNotBlank();
    }

    @Test
    void contract_checkAuth_validCredentials_returnsTrue() {
        ResponseEntity<Map<String, Boolean>> resp = exchange(
                "/rpc/logistics/checkAuth",
                new CheckAuthRequest(validAuthJson()),
                new ParameterizedTypeReference<>() {});
        assertThat(resp.getBody()).containsEntry("result", true);
    }

    @Test
    void contract_checkAuth_invalidCredentials_returnsFalse() {
        ResponseEntity<Map<String, Boolean>> resp = exchange(
                "/rpc/logistics/checkAuth",
                new CheckAuthRequest(invalidAuthJson()),
                new ParameterizedTypeReference<>() {});
        assertThat(resp.getBody()).containsEntry("result", false);
    }

    /**
     * checkAuth must never throw — malformed JSON has to collapse to {@code result=false},
     * not an HTTP 5xx. Pins the "never throws" half of the {@code LogisticsProvider} contract
     * so providers can't regress to letting parse errors escape.
     */
    @Test
    void contract_checkAuth_malformedJson_returnsFalse() {
        ResponseEntity<Map<String, Boolean>> resp = exchange(
                "/rpc/logistics/checkAuth",
                new CheckAuthRequest("not-json"),
                new ParameterizedTypeReference<>() {});
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).containsEntry("result", false);
    }

    @Test
    void contract_calcShipFee_missingChannelId_returnsCode120() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(null, 300.0, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("120");
    }

    /**
     * calcShipFee must never throw (mirror of {@link #contract_checkAuth_malformedJson_returnsFalse}
     * for the rate side). Null weight is the most common malformed-input footgun — a regression
     * to {@code NullPointerException} surfaces as HTTP 500 to the client instead of a structured
     * {@code code=120}. Every provider must collapse it to an envelope, not an exception.
     */
    @Test
    void contract_calcShipFee_nullWeight_returnsCode120() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(channelId(), null, "US"),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("120");
    }

    /**
     * Same shape as {@link #contract_calcShipFee_nullWeight_returnsCode120} for the other
     * required field. Pins the never-throws half of the {@code calcShipFee} contract for
     * the country argument; provider templates already short-circuit on null/blank.
     */
    @Test
    void contract_calcShipFee_nullCountry_returnsCode120() {
        CalcResult body = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(channelId(), 300.0, null),
                CalcResult.class).getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isFalse();
        assertThat(body.code()).isEqualTo("120");
    }
}
