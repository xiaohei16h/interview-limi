package com.example.logistics.provider.fedex;

import com.example.logistics.exception.LogisticsException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Deterministic in-memory {@link FedexClient} for tests and local dev — no network. Activated
 * by {@code logistics.fedex.client=fake} (see {@code application-test.yml}).
 *
 * <p>Mirrors {@code DhlFakeClient}: a {@code force-fail} apiKey triggers carrier-outage
 * simulation, served destinations return a stub rate, others return
 * {@link Optional#empty()}.
 */
@Component
@ConditionalOnProperty(name = "logistics.fedex.client", havingValue = "fake")
public class FedexFakeClient implements FedexClient {

    /** Test seam: set channel auth_json.apiKey to this value to simulate a carrier outage. */
    public static final String FORCE_FAIL_KEY = "force-fail";

    private static final String TRACKING_PREFIX = "FX";
    private static final Set<String> SERVED = Set.of("US", "CN", "DE", "GB", "JP");
    private static final BigDecimal FAKE_FEE = new BigDecimal("24.50");
    private static final String FAKE_CURRENCY = "USD";

    private final AtomicLong sequence = new AtomicLong(
            ThreadLocalRandom.current().nextLong(10_000_000L, 100_000_000L));

    @Override
    public String createShipment(String apiKey) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            throw new LogisticsException("FedEx createShipment rejected: simulated carrier outage");
        }
        return TRACKING_PREFIX + sequence.getAndIncrement();
    }

    @Override
    public String fetchLabel(String apiKey, String trackingNumber) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            throw new LogisticsException("FedEx fetchLabel rejected: simulated carrier outage");
        }
        return "https://api.fedex.example.local/labels/" + trackingNumber + ".pdf";
    }

    @Override
    public Optional<FedexRate> quoteRate(String apiKey, double weightGram, String targetCountry) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            return Optional.empty();
        }
        if (targetCountry == null || !SERVED.contains(targetCountry.toUpperCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of(new FedexRate(FAKE_FEE, FAKE_CURRENCY));
    }
}
