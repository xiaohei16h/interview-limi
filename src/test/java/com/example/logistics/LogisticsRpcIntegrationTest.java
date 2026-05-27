package com.example.logistics;

import com.example.logistics.controller.LogisticsController.AllocateTrackNumberRequest;
import com.example.logistics.controller.LogisticsController.CheckAuthRequest;
import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.repository.TrackNumberPoolRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LogisticsRpcIntegrationTest extends AbstractProviderIntegrationTest {

    @Autowired
    private TrackNumberPoolRepository trackNumberPoolRepository;

    @BeforeEach
    void resetTrackPool() {
        var rows = trackNumberPoolRepository.findAll();
        rows.forEach(row -> row.setAllocated(false));
        trackNumberPoolRepository.saveAll(rows);
        trackNumberPoolRepository.flush();
    }

    @Test
    void allocateTrackNumber_thenAllocateLabel_endToEnd() {
        ResponseEntity<TrackNumber> tnResp = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(1L),
                TrackNumber.class
        );
        assertThat(tnResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TrackNumber tn = tnResp.getBody();
        assertThat(tn).isNotNull();
        assertThat(tn.trackNumber()).isNotBlank();

        ResponseEntity<Label> labelResp = post("/rpc/logistics/allocateLabel", tn, Label.class);
        assertThat(labelResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(labelResp.getBody()).isNotNull();
        assertThat(labelResp.getBody().labelUrl())
                .isEqualTo("https://demo.local/labels/" + tn.trackNumber() + ".pdf");
    }

    @Test
    void calcShipFee_returnsMatchedRule() {
        ResponseEntity<CalcResult> resp = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(1L, 300.0, "US"),
                CalcResult.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        CalcResult body = resp.getBody();
        assertThat(body).isNotNull();
        assertThat(body.success()).isTrue();
        assertThat(body.code()).isEqualTo("0");
        assertThat(body.fee()).isEqualByComparingTo(new BigDecimal("8.50"));
        assertThat(body.currencyCode()).isEqualTo("USD");
    }

    @Test
    void calcShipFee_outOfRange_returnsCode103() {
        ResponseEntity<CalcResult> resp = post(
                "/rpc/logistics/calcShipFee",
                new CalcContext(1L, 5000.0, "US"),
                CalcResult.class
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().success()).isFalse();
        assertThat(resp.getBody().code()).isEqualTo("103");
    }

    @Test
    void checkAuth_validCredentials_returnsTrue() {
        ResponseEntity<Map<String, Boolean>> resp = exchange(
                "/rpc/logistics/checkAuth",
                new CheckAuthRequest("{\"appKey\":\"demo\",\"appSecret\":\"s3cret\"}"),
                new ParameterizedTypeReference<>() {}
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).containsEntry("result", true);
    }

    @Test
    void checkAuth_invalidCredentials_returnsFalse() {
        ResponseEntity<Map<String, Boolean>> resp = exchange(
                "/rpc/logistics/checkAuth",
                new CheckAuthRequest("{\"appKey\":\"demo\",\"appSecret\":\"wrong\"}"),
                new ParameterizedTypeReference<>() {}
        );
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).containsEntry("result", false);
    }

    @Test
    void allocateTrackNumber_drainsPool_returns409() {
        // Seeded pool has 5 rows. Drain it then expect HTTP 409 from the next call.
        for (int i = 0; i < 5; i++) {
            ResponseEntity<TrackNumber> r = post(
                    "/rpc/logistics/allocateTrackNumber",
                    new AllocateTrackNumberRequest(1L),
                    TrackNumber.class
            );
            assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        }
        ResponseEntity<String> finalResp = post(
                "/rpc/logistics/allocateTrackNumber",
                new AllocateTrackNumberRequest(1L),
                String.class
        );
        assertThat(finalResp.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }
}
