package com.example.logistics;

import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.exception.LogisticsException;
import com.example.logistics.repository.TrackNumberPoolRepository;
import com.example.logistics.service.LogisticsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class DefaultLogisticsServiceTest {

    @Autowired
    private LogisticsService logisticsService;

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
    void allocateTrackNumber_returnsFirstAvailable_andMarksAllocated() {
        TrackNumber first = logisticsService.allocateTrackNumber(1L);
        assertThat(first).isNotNull();
        assertThat(first.trackNumber()).isNotBlank();

        TrackNumber second = logisticsService.allocateTrackNumber(1L);
        assertThat(second.trackNumber()).isNotEqualTo(first.trackNumber());
    }

    @Test
    void allocateTrackNumber_drainsPool_throwsLogisticsException() {
        // Pool has 5 seeded rows; allocate exactly 5 then expect failure on the 6th.
        for (int i = 0; i < 5; i++) {
            logisticsService.allocateTrackNumber(1L);
        }
        assertThatThrownBy(() -> logisticsService.allocateTrackNumber(1L))
                .isInstanceOf(LogisticsException.class)
                .hasMessageContaining("pool exhausted");
    }

    @Test
    void allocateLabel_returnsLabelUrl() {
        // Router resolves channel via the pool, so the track number must come from allocate.
        TrackNumber allocated = logisticsService.allocateTrackNumber(1L);
        Label label = logisticsService.allocateLabel(allocated);
        assertThat(label.labelUrl())
                .isEqualTo("https://demo.local/labels/" + allocated.trackNumber() + ".pdf");
    }

    @Test
    void allocateLabel_blankTrackNumber_throws() {
        assertThatThrownBy(() -> logisticsService.allocateLabel(new TrackNumber("")))
                .isInstanceOf(LogisticsException.class);
        assertThatThrownBy(() -> logisticsService.allocateLabel(null))
                .isInstanceOf(LogisticsException.class);
    }

    @Test
    void allocateLabel_unknownTrackNumber_throws() {
        assertThatThrownBy(() -> logisticsService.allocateLabel(new TrackNumber("DOES-NOT-EXIST")))
                .isInstanceOf(LogisticsException.class)
                .hasMessageContaining("unknown track number");
    }

    @Test
    void calcShipFee_matchesUSWithin500g() {
        CalcResult r = logisticsService.calcShipFee(new CalcContext(1L, 300.0, "US"));
        assertThat(r.success()).isTrue();
        assertThat(r.code()).isEqualTo("0");
        assertThat(r.fee()).isEqualByComparingTo(new BigDecimal("8.50"));
        assertThat(r.currencyCode()).isEqualTo("USD");
    }

    @Test
    void calcShipFee_outOfWeightRange_returnsCode103() {
        CalcResult r = logisticsService.calcShipFee(new CalcContext(1L, 5000.0, "US"));
        assertThat(r.success()).isFalse();
        assertThat(r.code()).isEqualTo("103");
    }

    @Test
    void calcShipFee_invalidInput_returnsCode120() {
        CalcResult r = logisticsService.calcShipFee(new CalcContext(null, null, null));
        assertThat(r.success()).isFalse();
        assertThat(r.code()).isEqualTo("120");
    }

    @Test
    void checkAuth_validCredentials_returnsTrue() {
        boolean ok = logisticsService.checkAuth("{\"appKey\":\"demo\",\"appSecret\":\"s3cret\"}");
        assertThat(ok).isTrue();
    }

    @Test
    void checkAuth_wrongSecret_returnsFalse() {
        boolean ok = logisticsService.checkAuth("{\"appKey\":\"demo\",\"appSecret\":\"wrong\"}");
        assertThat(ok).isFalse();
    }

    @Test
    void checkAuth_malformedJson_returnsFalse() {
        assertThat(logisticsService.checkAuth("not-json")).isFalse();
        assertThat(logisticsService.checkAuth("")).isFalse();
        assertThat(logisticsService.checkAuth(null)).isFalse();
    }
}
