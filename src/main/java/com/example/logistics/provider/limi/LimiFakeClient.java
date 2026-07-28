
package com.example.logistics.provider.limi;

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
@ConditionalOnProperty(name = "logistics.limi.client", havingValue = "fake")
public class LimiFakeClient implements LimiClient {

    /** Test seam: set either token to this string to simulate a carrier outage. */
    public static final String FORCE_FAIL_KEY = "force-fail";

    private static final String TRACKING_PREFIX = "LMI";
    private static final Set<String> SERVED = Set.of("CN", "US", "GB");
    private static final BigDecimal FAKE_FEE = new BigDecimal("12.34");
    private static final String FAKE_CURRENCY = "USD";

    private final AtomicLong sequence = new AtomicLong(
            ThreadLocalRandom.current().nextLong(10_000_000L, 100_000_000L));

    @Override
    public String createShipment(String userToken, String developerToken) {
        if (isForcedFailure(userToken, developerToken)) {
            throw new LogisticsException("createShipment rejected: simulated carrier outage");
        }
        return TRACKING_PREFIX + sequence.getAndIncrement();
    }

    @Override
    public String fetchLabel(String userToken, String developerToken, String trackingNumber) {
        if (isForcedFailure(userToken, developerToken)) {
            throw new LogisticsException("fetchLabel rejected: simulated carrier outage");
        }
        return "https://api.limi.example.local/labels/" + trackingNumber + ".pdf";
    }

    @Override
    public Optional<LimiRate> quoteRate(
            String userToken, String developerToken, double weightGram, String targetCountry) {
        if (isForcedFailure(userToken, developerToken)) {
            return Optional.empty();
        }
        if (targetCountry == null || !SERVED.contains(targetCountry.toUpperCase(Locale.ROOT))) {
            return Optional.empty();
        }
        return Optional.of(new LimiRate(FAKE_FEE, FAKE_CURRENCY));
    }

    private boolean isForcedFailure(String userToken, String developerToken) {
        return FORCE_FAIL_KEY.equals(userToken) || FORCE_FAIL_KEY.equals(developerToken);
    }
}
