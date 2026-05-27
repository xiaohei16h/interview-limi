package com.example.logistics.provider.usps;

import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.entity.LogisticsChannel;
import com.example.logistics.entity.TrackNumberPool;
import com.example.logistics.exception.LogisticsException;
import com.example.logistics.provider.AuthJsons;
import com.example.logistics.provider.ChannelSeed;
import com.example.logistics.provider.LogisticsChannelIds;
import com.example.logistics.provider.LogisticsProvider;
import com.example.logistics.provider.LogisticsResultCode;
import com.example.logistics.provider.TrackNumberPoolIds;
import com.example.logistics.repository.TrackNumberPoolRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Reference provider — registry-on-allocate tracking. Demonstrates carrier-specific behaviors
 * that differ from {@code ChinaPostProvider}:
 * <ul>
 *   <li>Tracking numbers are generated at allocate-time (USPS Mailing Standards format),
 *       not drawn from a pre-seeded pool.</li>
 *   <li>Fees use hardcoded flat-rate domestic pricing, not the {@code ship_fee_rule} table.</li>
 *   <li>Auth uses a single {@code apiKey} token, not {@code appKey + appSecret}.</li>
 * </ul>
 *
 * <p>The provider still registers each generated tracking number in {@code track_number_pool}
 * (with {@code allocated=true} from the start, and a row ID in the {@code [10^9, MAX)} range
 * to never collide with pre-seeded pool IDs) so the router can resolve a track number back to
 * its channel for {@code allocateLabel}. See {@code provider/AGENTS.md} for the pool contract.
 */
@Component
public class UspsProvider implements LogisticsProvider {

    public static final String CODE = "USPS";
    public static final long CHANNEL_ID = LogisticsChannelIds.USPS;

    // USPS Priority Mail flat-rate pricing (US domestic only, simplified).
    // Convention shared with every other carrier (Pattern A multi-country seed +
    // Pattern B/C templates): SUPPORTED_COUNTRIES is the single source of truth
    // for "what does this carrier ship to", consumed by both calcShipFee's
    // country gate and the scaffold's --info / --list introspection.
    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("US");
    private static final double WEIGHT_TIER_BREAK_G = 453.0; // 1 lb in grams
    private static final BigDecimal FEE_UNDER_1LB = new BigDecimal("7.20");
    private static final BigDecimal FEE_OVER_1LB = new BigDecimal("13.50");
    private static final String USD = "USD";

    // Per USPS Mailing Standards: 22-digit tracking IMpb begins with this service-type prefix.
    private static final String TRACKING_PREFIX = "94001118995640";
    private static final int TRACKING_ATTEMPTS = 5;

    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public UspsProvider(TrackNumberPoolRepository trackNumberPoolRepository) {
        this.trackNumberPoolRepository = trackNumberPoolRepository;
    }

    @Override
    public String providerCode() {
        return CODE;
    }

    @Override
    public List<ChannelSeed> defaultChannels() {
        return List.of(new ChannelSeed(
                CHANNEL_ID,
                "USPS Priority",
                "{\"apiKey\":\"usps-key-xyz\"}"));
    }

    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) {
        for (int attempt = 0; attempt < TRACKING_ATTEMPTS; attempt++) {
            String tn = generateTrackingNumber();
            if (trackNumberPoolRepository.findByTrackNumber(tn).isPresent()) {
                continue;
            }
            TrackNumberPool row = new TrackNumberPool();
            row.setId(TrackNumberPoolIds.generateRegistryId());
            row.setChannelId(channel.getId());
            row.setTrackNumber(tn);
            row.setAllocated(true);
            trackNumberPoolRepository.save(row);
            return new TrackNumber(tn);
        }
        throw new LogisticsException("USPS tracking number generation failed after "
                + TRACKING_ATTEMPTS + " attempts");
    }

    @Override
    public Label allocateLabel(LogisticsChannel channel, TrackNumber trackNumber) {
        return new Label("https://tools.usps.com/labels/" + trackNumber.trackNumber() + ".zpl");
    }

    @Override
    public CalcResult calcShipFee(LogisticsChannel channel, CalcContext context) {
        if (context.weightGram() == null
                || context.targetCountry() == null
                || context.targetCountry().isBlank()) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        if (!SUPPORTED_COUNTRIES.contains(context.targetCountry().toUpperCase(Locale.ROOT))) {
            return new CalcResult(false, null, null, LogisticsResultCode.UNSUPPORTED_COUNTRY);
        }
        BigDecimal fee = context.weightGram() <= WEIGHT_TIER_BREAK_G ? FEE_UNDER_1LB : FEE_OVER_1LB;
        return new CalcResult(true, fee, USD, LogisticsResultCode.SUCCESS);
    }

    @Override
    public boolean checkAuth(LogisticsChannel channel, String authJson) {
        Map<String, String> incoming = AuthJsons.parse(authJson);
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (incoming == null || stored == null) {
            return false;
        }
        String apiKey = incoming.get("apiKey");
        return apiKey != null && apiKey.equals(stored.get("apiKey"));
    }

    private String generateTrackingNumber() {
        long suffix = ThreadLocalRandom.current().nextLong(10_000_000L, 100_000_000L);
        return TRACKING_PREFIX + suffix;
    }
}
