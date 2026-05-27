package com.example.logistics.provider.chinapost;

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

/**
 * Reference provider — pool-based tracking. Track numbers come from a pre-seeded DB pool,
 * labels are simple URL templates, fees come from a weight-band rule table,
 * and auth is appKey + appSecret equality.
 *
 * <p>Use this class as the template for new <i>pool-style</i> carriers. For
 * <i>registry-style</i> carriers (carrier-API-generated tracking), copy {@code UspsProvider}
 * instead. The full add-a-provider guide lives in {@code provider/AGENTS.md}.
 */
@Component
public class ChinaPostProvider implements LogisticsProvider {

    public static final String CODE = "CHINA_POST";
    public static final long CHANNEL_ID = LogisticsChannelIds.CHINA_POST;

    private static final Logger log = LoggerFactory.getLogger(ChinaPostProvider.class);

    private final TrackNumberPoolRepository trackNumberPoolRepository;
    private final ShipFeeRuleRepository shipFeeRuleRepository;

    public ChinaPostProvider(TrackNumberPoolRepository trackNumberPoolRepository,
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
        return List.of(new ChannelSeed(
                CHANNEL_ID,
                "ChinaPost",
                "{\"appKey\":\"demo\",\"appSecret\":\"s3cret\"}"));
    }

    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) {
        TrackNumberPool row = trackNumberPoolRepository
                .findFirstByChannelIdAndAllocatedFalseOrderByIdAsc(channel.getId())
                .orElseThrow(() -> new LogisticsException(
                        "track number pool exhausted: channelId=" + channel.getId()));
        row.setAllocated(true);
        trackNumberPoolRepository.save(row);
        return new TrackNumber(row.getTrackNumber());
    }

    @Override
    public Label allocateLabel(LogisticsChannel channel, TrackNumber trackNumber) {
        return new Label("https://demo.local/labels/" + trackNumber.trackNumber() + ".pdf");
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
     * Idempotently seeds the ChinaPost-specific demo data — five pool rows for CN0001..CN0005
     * and three weight-banded fee rules. Channel seeding is handled centrally by
     * {@code LogisticsChannelInitializer} via {@link #defaultChannels()}.
     *
     * <p>This is intentionally a per-provider concern (it references this provider's
     * {@link #CHANNEL_ID}); a new provider that does not need pool/rule data does not need
     * to implement anything similar.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void bootstrapDemoData() {
        seedPoolRow(1L, "CN0001");
        seedPoolRow(2L, "CN0002");
        seedPoolRow(3L, "CN0003");
        seedPoolRow(4L, "CN0004");
        seedPoolRow(5L, "CN0005");
        seedFeeRule(1L, "US", 0.0, 500.0, new BigDecimal("8.50"), "USD");
        seedFeeRule(2L, "US", 500.0, 2000.0, new BigDecimal("15.00"), "USD");
        seedFeeRule(3L, "GB", 0.0, 500.0, new BigDecimal("12.00"), "USD");
    }

    private void seedPoolRow(long id, String trackNumber) {
        if (trackNumberPoolRepository.findById(id).isPresent()) {
            return;
        }
        TrackNumberPool row = new TrackNumberPool();
        row.setId(id);
        row.setChannelId(CHANNEL_ID);
        row.setTrackNumber(trackNumber);
        row.setAllocated(false);
        trackNumberPoolRepository.save(row);
        log.info("Seeded track_number_pool id={} trackNumber={} channel={}",
                id, trackNumber, CHANNEL_ID);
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
        log.info("Seeded ship_fee_rule id={} country={} {}g-{}g fee={} {}",
                id, country, lower, upper, fee, currency);
    }
}
