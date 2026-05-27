
package com.example.logistics.provider.aramex;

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

@Component
public class AramexProvider implements LogisticsProvider {

    public static final String CODE = "ARAMEX";

    public static final long CHANNEL_ID = LogisticsChannelIds.ARAMEX;

    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("US", "GB", "AE");

    private final AramexClient client;
    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public AramexProvider(
            AramexClient client,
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
                "Aramex Carrier",
                "{\"apiKey\":\"aramex-demo-key\"}"));
    }

    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) throws LogisticsException {
        String apiKey = requireApiKey(channel);
        String tn = client.createShipment(apiKey);
        if (trackNumberPoolRepository.findByTrackNumber(tn).isPresent()) {
            throw new LogisticsException(CODE + " returned duplicate trackingNumber: " + tn);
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
        String apiKey = requireApiKey(channel);
        return new Label(client.fetchLabel(apiKey, trackNumber.trackNumber()));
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
        Optional<AramexRate> quote = client.quoteRate(
                stored.get("apiKey"), context.weightGram(), country);
        if (quote.isEmpty()) {
            return new CalcResult(false, null, null, LogisticsResultCode.NO_RULE_MATCHED);
        }
        AramexRate r = quote.get();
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

    /**
     * Pull and validate the carrier API key from {@code auth_json}. Throws so
     * {@code allocate*} surfaces HTTP 409 (a missing api key is a config bug).
     */
    private String requireApiKey(LogisticsChannel channel) {
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (stored == null || stored.get("apiKey") == null || stored.get("apiKey").isBlank()) {
            throw new LogisticsException(
                    CODE + " channel " + channel.getId() + " is missing auth_json.apiKey");
        }
        return stored.get("apiKey");
    }
}
