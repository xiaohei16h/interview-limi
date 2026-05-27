package com.example.logistics.provider.dhl;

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
 * Deterministic in-memory {@link DhlClient} for tests and local dev — no network. Activated by
 * {@code logistics.dhl.client=fake} (see {@code application-test.yml}).
 *
 * <p>Mirrors the production contract surface:
 * <ul>
 *   <li>{@link #createShipment(String)} returns a unique fake tracking number per call.</li>
 *   <li>{@link #fetchLabel(String, String)} echoes the tracking number into a fake URL.</li>
 *   <li>{@link #quoteRate(String, double, String)} returns:
 *     <ul>
 *       <li>a stub rate for served destinations (DE / GB / US),</li>
 *       <li>{@link Optional#empty()} for everything else,</li>
 *       <li>{@link Optional#empty()} for {@code apiKey == "force-fail"} (used by tests to
 *           exercise the {@code NO_RULE_MATCHED} branch).</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * <p>The "force-fail" apiKey is the integration-test seam for simulating a carrier outage
 * without rebuilding the client. Production DHL channels never store that string.
 */
@Component
@ConditionalOnProperty(name = "logistics.dhl.client", havingValue = "fake")
public class DhlFakeClient implements DhlClient {

    public static final String FORCE_FAIL_KEY = "force-fail";

    private static final String TRACKING_PREFIX = "JD";
    private static final Set<String> SERVED = Set.of("DE", "GB", "US");
    private static final BigDecimal FAKE_FEE = new BigDecimal("18.75");
    private static final String FAKE_CURRENCY = "USD";

    private final AtomicLong sequence = new AtomicLong(
            ThreadLocalRandom.current().nextLong(10_000_000L, 100_000_000L));

    @Override
    public String createShipment(String apiKey) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            throw new LogisticsException("DHL createShipment rejected: simulated carrier outage");
        }
        return TRACKING_PREFIX + sequence.getAndIncrement() + "DE";
    }

    @Override
    public String fetchLabel(String apiKey, String trackingNumber) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            throw new LogisticsException("DHL fetchLabel rejected: simulated carrier outage");
        }
        return "https://api.dhl.example.local/labels/" + trackingNumber + ".pdf";
    }

    @Override
    public Optional<DhlRate> quoteRate(String apiKey, double weightGram, String targetCountry) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            return Optional.empty();
        }
        if (targetCountry == null || !SERVED.contains(targetCountry.toUpperCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of(new DhlRate(FAKE_FEE, FAKE_CURRENCY));
    }
}
