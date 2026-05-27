package com.example.logistics.provider.fedex;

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

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * FedEx — HTTP-backed registry-on-allocate provider. Same shape as {@code DhlProvider}; the
 * only differences are the carrier code, channel id, served-countries set, and the
 * {@link FedexClient} implementation it depends on.
 */
@Component
public class FedexProvider implements LogisticsProvider {

    public static final String CODE = "FEDEX";
    public static final long CHANNEL_ID = LogisticsChannelIds.FEDEX;

    /** Countries this FedEx demo channel is allowed to ship to. */
    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("US", "CN", "DE", "GB", "JP");

    private final FedexClient client;
    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public FedexProvider(FedexClient client,
                         TrackNumberPoolRepository trackNumberPoolRepository) {
        this.client = client;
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
                "FedEx International",
                "{\"apiKey\":\"fedex-demo-key\"}"));
    }

    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) {
        String apiKey = requireApiKey(channel);
        String tn = client.createShipment(apiKey);
        if (trackNumberPoolRepository.findByTrackNumber(tn).isPresent()) {
            throw new LogisticsException("FedEx returned duplicate trackingNumber: " + tn);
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
    public Label allocateLabel(LogisticsChannel channel, TrackNumber trackNumber) {
        String apiKey = requireApiKey(channel);
        String url = client.fetchLabel(apiKey, trackNumber.trackNumber());
        return new Label(url);
    }

    @Override
    public CalcResult calcShipFee(LogisticsChannel channel, CalcContext context) {
        if (context.weightGram() == null
                || context.targetCountry() == null
                || context.targetCountry().isBlank()) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        String country = context.targetCountry().toUpperCase(Locale.ROOT);
        if (!SUPPORTED_COUNTRIES.contains(country)) {
            return new CalcResult(false, null, null, LogisticsResultCode.UNSUPPORTED_COUNTRY);
        }
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (stored == null || stored.get("apiKey") == null) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        Optional<FedexRate> quote = client.quoteRate(stored.get("apiKey"), context.weightGram(), country);
        if (quote.isEmpty()) {
            return new CalcResult(false, null, null, LogisticsResultCode.NO_RULE_MATCHED);
        }
        FedexRate r = quote.get();
        return new CalcResult(true, r.fee(), r.currencyCode(), LogisticsResultCode.SUCCESS);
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

    private String requireApiKey(LogisticsChannel channel) {
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (stored == null || stored.get("apiKey") == null || stored.get("apiKey").isBlank()) {
            throw new LogisticsException(
                    "FedEx channel " + channel.getId() + " is missing auth_json.apiKey");
        }
        return stored.get("apiKey");
    }
}
