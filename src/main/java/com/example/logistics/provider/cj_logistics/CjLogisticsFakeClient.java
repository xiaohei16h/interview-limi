
package com.example.logistics.provider.cj_logistics;

import com.example.logistics.exception.LogisticsException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

@Component
@ConditionalOnProperty(name = "logistics.cj_logistics.client", havingValue = "fake")
public class CjLogisticsFakeClient implements CjLogisticsClient {

    /** Test seam: set channel auth_json.apiKey to this string to simulate a carrier outage. */
    public static final String FORCE_FAIL_KEY = "force-fail";

    private static final String TRACKING_PREFIX = "CJ";
    private static final Set<String> SERVED = Set.of("KR", "JP", "CN", "TW", "HK", "SG", "US", "GB", "DE", "FR");
    private static final BigDecimal FAKE_FEE = new BigDecimal("12.34");
    private static final String FAKE_CURRENCY = "USD";

    private final AtomicLong sequence = new AtomicLong(
            ThreadLocalRandom.current().nextLong(10_000_000L, 100_000_000L));

    @Override
    public String createShipment(String apiKey) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            throw new LogisticsException("createShipment rejected: simulated carrier outage");
        }
        return TRACKING_PREFIX + sequence.getAndIncrement();
    }

    @Override
    public String fetchLabel(String apiKey, String trackingNumber) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            throw new LogisticsException("fetchLabel rejected: simulated carrier outage");
        }
        return "https://api.cj_logistics.example.local/labels/" + trackingNumber + ".pdf";
    }

    @Override
    public Optional<CjLogisticsRate> quoteRate(String apiKey, double weightGram, String targetCountry) {
        if (FORCE_FAIL_KEY.equals(apiKey)) {
            return Optional.empty();
        }
        if (targetCountry == null || !SERVED.contains(targetCountry.toUpperCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of(new CjLogisticsRate(FAKE_FEE, FAKE_CURRENCY));
    }
}
