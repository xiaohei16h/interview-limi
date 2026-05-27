
package com.example.logistics.provider.ups;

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
 * UPS — HTTP-backed registry-on-allocate provider. Same shape as {@code DhlProvider} and
 * {@code FedexProvider}; the only differences are the carrier code, channel id,
 * served-countries set, and the {@link UpsClient} implementation it depends on.
 *
 * <p>Tracking numbers are issued by the UPS API in the {@code 1Z[6-acct][2-svc][8-num][1-check]}
 * format. We delegate that detail to {@link UpsClient}; the fake client produces an opaque
 * {@code 1Z…} string suitable for round-trip tests.
 */
@Component
public class UpsProvider implements LogisticsProvider {

    public static final String CODE = "UPS";

    public static final long CHANNEL_ID = LogisticsChannelIds.UPS;

    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("US", "CA", "GB", "DE", "FR", "CN", "JP", "AU");

    private final UpsClient client;
    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public UpsProvider(
            UpsClient client,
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
        // NOTE: default is apiKey-only; add keys here if your carrier needs more
        // (see provider/AGENTS.md § auth_json — also update checkAuth + requireApiKey).
        return List.of(new ChannelSeed(
                CHANNEL_ID,
                "UPS Worldwide Express",
                "{\"apiKey\":\"ups-demo-key\"}"));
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
        Optional<UpsRate> quote = client.quoteRate(
                stored.get("apiKey"), context.weightGram(), country);
        if (quote.isEmpty()) {
            return new CalcResult(false, null, null, LogisticsResultCode.NO_RULE_MATCHED);
        }
        UpsRate r = quote.get();
        return new CalcResult(true, r.fee(), r.currencyCode(), LogisticsResultCode.SUCCESS);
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
        // defaultChannels() + requireApiKey() in lockstep.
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
