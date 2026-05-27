
package com.example.logistics.provider.amazon_logistics;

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

@Component
public class AmazonLogisticsProvider implements LogisticsProvider {

    public static final String CODE = "AMAZON_LOGISTICS";

    public static final long CHANNEL_ID = LogisticsChannelIds.AMAZON_LOGISTICS;

    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("US", "GB", "DE", "FR", "IT", "ES", "CA", "JP");

    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public AmazonLogisticsProvider(TrackNumberPoolRepository trackNumberPoolRepository) {
        this.trackNumberPoolRepository = trackNumberPoolRepository;
    }

    @Override
    public String providerCode() {
        return CODE;
    }

    @Override
    public List<ChannelSeed> defaultChannels() {
        // The authJson SHAPE is YOUR CHOICE — define whatever keys checkAuth() reads.
        return List.of(new ChannelSeed(
                CHANNEL_ID,
                "AmazonLogistics Carrier",
                "{\"apiKey\":\"amazon_logistics-demo-key\"}"));
    }


    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) throws LogisticsException {
        // Amazon Logistics TBA format: "TBA" + 12 digits (the format printed on
        // AMZL labels, e.g. TBA123456789012). The 12-digit space (10^12) makes
        // accidental collision astronomically unlikely; the findByTrackNumber
        // guard below still surfaces any actual collision as a LogisticsException
        // rather than letting the unique constraint fail at DB write.
        String tn = "TBA" + String.format("%012d",
                ThreadLocalRandom.current().nextLong(100_000_000_000L, 1_000_000_000_000L));

        if (trackNumberPoolRepository.findByTrackNumber(tn).isPresent()) {
            throw new LogisticsException("AmazonLogistics tracking collision: " + tn);
        }
        TrackNumberPool row = new TrackNumberPool();
        row.setId(TrackNumberPoolIds.generateRegistryId());
        row.setChannelId(channel.getId());
        row.setTrackNumber(tn);
        row.setAllocated(true);
        trackNumberPoolRepository.save(row);
        return new TrackNumber(tn);
    }

    @Override
    public Label allocateLabel(LogisticsChannel channel, TrackNumber trackNumber) throws LogisticsException {
        // AMZL labels are served from Amazon's internal label-render service —
        // the integration owns the (account, tracking) → URL mapping rather
        // than making an upstream call. Pattern B carriers express that as a
        // URL template (the same way USPS / YTO do); no Client interface
        // needed because there is no remote endpoint to swap a fake for.
        return new Label("https://logistics.amazon.example.local/labels/"
                + trackNumber.trackNumber() + ".pdf");
    }

    @Override
    public CalcResult calcShipFee(LogisticsChannel channel, CalcContext context) {
        // Validate input — INVALID_INPUT for missing fields.
        if (context.weightGram() == null
                || context.targetCountry() == null
                || context.targetCountry().isBlank()) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        // Reject destinations this carrier never serves — UNSUPPORTED_COUNTRY.
        String country = context.targetCountry().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_COUNTRIES.contains(country)) {
            return new CalcResult(false, null, null, LogisticsResultCode.UNSUPPORTED_COUNTRY);
        }
        // AMZL doesn't publish public rates; this is a weight-banded approximation
        // mirroring Amazon's typical Standard / Expedited tier pricing for the
        // sub-5 kg shipments AMZL handles. Anything heavier falls back to
        // NO_RULE_MATCHED, which is the right code for "carrier doesn't quote
        // for this weight" per LogisticsResultCode.
        double grams = context.weightGram();
        BigDecimal fee;
        if (grams <= 500.0) {
            fee = new BigDecimal("5.99");
        } else if (grams <= 2000.0) {
            fee = new BigDecimal("11.99");
        } else if (grams <= 5000.0) {
            fee = new BigDecimal("18.99");
        } else {
            return new CalcResult(false, null, null, LogisticsResultCode.NO_RULE_MATCHED);
        }
        return new CalcResult(true, fee, "USD", LogisticsResultCode.SUCCESS);
    }

    @Override
    public boolean checkAuth(LogisticsChannel channel, String authJson) {
        Map<String, String> incoming = AuthJsons.parse(authJson);
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (incoming == null || stored == null) {
            return false;
        }
        // NOTE: apiKey-only comparison. For appKey+appSecret (ChinaPost-style),
        // see provider/AGENTS.md § auth_json — switching shape requires editing
        // defaultChannels() above in lockstep.
        String apiKey = incoming.get("apiKey");
        return apiKey != null && apiKey.equals(stored.get("apiKey"));
    }
}
