
package com.example.logistics.provider.la_poste_tunisienne;

import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.entity.LogisticsChannel;
import com.example.logistics.entity.ShipFeeRule;
import com.example.logistics.entity.TrackNumberPool;
import com.example.logistics.exception.LogisticsException;
import com.example.logistics.provider.AuthJsons;
import com.example.logistics.provider.ChannelSeed;
import com.example.logistics.provider.LogisticsChannelIds;
import com.example.logistics.provider.LogisticsProvider;
import com.example.logistics.provider.LogisticsResultCode;
import com.example.logistics.repository.ShipFeeRuleRepository;
import com.example.logistics.repository.TrackNumberPoolRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

@Component
public class LaPosteTunisienneProvider implements LogisticsProvider {

    public static final String CODE = "LA_POSTE_TUNISIENNE";

    public static final long CHANNEL_ID = LogisticsChannelIds.LA_POSTE_TUNISIENNE;

    /** Tracking prefix for the demo pool — substituted by the scaffold. */
    private static final String TRACKING_PREFIX = "TN";

    /** Destinations this carrier serves — substituted by the scaffold to the full --country list. */
    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("TN", "MA", "DZ", "LY", "FR", "IT", "US", "DE");

    /** Demo pool size — five pre-seeded track numbers is plenty for an integration test. */
    private static final int POOL_SIZE = 5;

    private static final Logger log = LoggerFactory.getLogger(LaPosteTunisienneProvider.class);

    private final TrackNumberPoolRepository trackNumberPoolRepository;
    private final ShipFeeRuleRepository shipFeeRuleRepository;

    public LaPosteTunisienneProvider(TrackNumberPoolRepository trackNumberPoolRepository,
                                ShipFeeRuleRepository shipFeeRuleRepository) {
        this.trackNumberPoolRepository = trackNumberPoolRepository;
        this.shipFeeRuleRepository = shipFeeRuleRepository;
    }

    @Override
    public String providerCode() {
        return CODE;
    }

    @Override
    public List<ChannelSeed> defaultChannels() {
        // Pattern A auth shape: appKey + appSecret. Edit checkAuth() in lockstep if you
        // change this — the two must agree.
        return List.of(new ChannelSeed(
                CHANNEL_ID,
                "LaPosteTunisienne Carrier",
                "{\"appKey\":\"la_poste_tunisienne-demo-key\",\"appSecret\":\"la_poste_tunisienne-demo-secret\"}"));
    }

    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) {
        TrackNumberPool row = trackNumberPoolRepository
                .findFirstByChannelIdAndAllocatedFalseOrderByIdAsc(channel.getId())
                .orElseThrow(() -> new LogisticsException(
                        CODE + " track number pool exhausted: channelId=" + channel.getId()));
        row.setAllocated(true);
        trackNumberPoolRepository.save(row);
        return new TrackNumber(row.getTrackNumber());
    }

    @Override
    public Label allocateLabel(LogisticsChannel channel, TrackNumber trackNumber) {
        return new Label("https://demo.local/" + CODE.toLowerCase()
                + "/labels/" + trackNumber.trackNumber() + ".pdf");
    }

    @Override
    public CalcResult calcShipFee(LogisticsChannel channel, CalcContext context) {
        if (context.weightGram() == null
                || context.targetCountry() == null
                || context.targetCountry().isBlank()) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        Optional<ShipFeeRule> matched = shipFeeRuleRepository
                .findFirstByChannelIdAndTargetCountryAndWeightLowerGLessThanEqualAndWeightUpperGGreaterThan(
                        channel.getId(),
                        context.targetCountry(),
                        context.weightGram(),
                        context.weightGram()
                );
        if (matched.isEmpty()) {
            return new CalcResult(false, null, null, LogisticsResultCode.NO_RULE_MATCHED);
        }
        ShipFeeRule rule = matched.get();
        return new CalcResult(true, rule.getFee(), rule.getCurrencyCode(), LogisticsResultCode.SUCCESS);
    }

    @Override
    public boolean checkAuth(LogisticsChannel channel, String authJson) {
        Map<String, String> incoming = AuthJsons.parse(authJson);
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (incoming == null || stored == null) {
            return false;
        }
        String appKey = incoming.get("appKey");
        String appSecret = incoming.get("appSecret");
        return appKey != null
                && appKey.equals(stored.get("appKey"))
                && appSecret != null
                && appSecret.equals(stored.get("appSecret"));
    }

    /**
     * Idempotently seeds the demo pool ({@value POOL_SIZE} rows) and a 3-band fee rule
     * table for every country in {@link #SUPPORTED_COUNTRIES}. Re-boot is safe: pool rows
     * are matched by track number (unique index), fee rules by their channel-scoped ID.
     *
     * <p>Iteration is over a {@link TreeSet} wrapping {@code SUPPORTED_COUNTRIES} so the
     * (country, band) → row-id mapping is deterministic across JVMs even though
     * {@code Set.of(...)} has no defined order. Re-ordering would shift IDs and break
     * the {@code findById} idempotency check.
     *
     * <p>If you replace the demo data with a real vendor manifest, keep the idempotency
     * guards — startup must remain a no-op once seeded.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void bootstrapDemoData() {
        for (int i = 1; i <= POOL_SIZE; i++) {
            seedPoolRow(CHANNEL_ID * 1000 + i,
                    TRACKING_PREFIX + String.format("%04d", i));
        }
        long feeRuleId = CHANNEL_ID * 1000 + 100;
        for (String country : new TreeSet<>(SUPPORTED_COUNTRIES)) {
            seedFeeRule(++feeRuleId, country, 0.0, 500.0,
                    new BigDecimal("8.50"), "USD");
            seedFeeRule(++feeRuleId, country, 500.0, 2000.0,
                    new BigDecimal("15.00"), "USD");
            seedFeeRule(++feeRuleId, country, 2000.0, 10000.0,
                    new BigDecimal("25.00"), "USD");
        }
    }

    private void seedPoolRow(long id, String trackNumber) {
        if (trackNumberPoolRepository.findByTrackNumber(trackNumber).isPresent()) {
            return;
        }
        TrackNumberPool row = new TrackNumberPool();
        row.setId(id);
        row.setChannelId(CHANNEL_ID);
        row.setTrackNumber(trackNumber);
        row.setAllocated(false);
        trackNumberPoolRepository.save(row);
        log.info("Seeded {} pool row id={} trackNumber={} channel={}",
                CODE, id, trackNumber, CHANNEL_ID);
    }

    private void seedFeeRule(long id, String country, double lower, double upper,
                             BigDecimal fee, String currency) {
        if (shipFeeRuleRepository.findById(id).isPresent()) {
            return;
        }
        ShipFeeRule rule = new ShipFeeRule();
        rule.setId(id);
        rule.setChannelId(CHANNEL_ID);
        rule.setTargetCountry(country);
        rule.setWeightLowerG(lower);
        rule.setWeightUpperG(upper);
        rule.setFee(fee);
        rule.setCurrencyCode(currency);
        shipFeeRuleRepository.save(rule);
        log.info("Seeded {} fee rule id={} country={} {}g-{}g fee={} {}",
                CODE, id, country, lower, upper, fee, currency);
    }
}
