
package com.example.logistics.provider.yto;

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
public class YtoProvider implements LogisticsProvider {

    public static final String CODE = "YTO";

    public static final long CHANNEL_ID = LogisticsChannelIds.YTO;

    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("CN");

    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public YtoProvider(TrackNumberPoolRepository trackNumberPoolRepository) {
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
                "Yto Carrier",
                "{\"apiKey\":\"yto-demo-key\"}"));
    }


    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) throws LogisticsException {
        String tn = "YT" + ThreadLocalRandom.current().nextLong(10_000_000L, 100_000_000L);

        if (trackNumberPoolRepository.findByTrackNumber(tn).isPresent()) {
            throw new LogisticsException("Yto tracking collision: " + tn);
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
        return new Label("https://demo.local/" + CODE.toLowerCase(Locale.ROOT)
                + "/labels/" + trackNumber.trackNumber() + ".pdf");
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
        BigDecimal fee = new BigDecimal("9.99");
        return new CalcResult(true, fee, "USD", LogisticsResultCode.SUCCESS);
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
}
