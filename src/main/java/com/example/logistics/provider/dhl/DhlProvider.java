package com.example.logistics.provider.dhl;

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
 * Reference provider — HTTP-backed registry-on-allocate. Demonstrates how to add a carrier
 * whose tracking numbers come from a remote API:
 * <ul>
 *   <li>Carrier calls go through {@link DhlClient} (interface); two implementations exist —
 *       {@link DhlHttpClient} (production, real HTTP) and {@link DhlFakeClient} (test/dev,
 *       canned data). The provider depends only on the interface.</li>
 *   <li>Each allocated tracking number is registered in {@code track_number_pool} with
 *       {@code allocated=true} and a row ID in {@code [10^9, MAX)} so it cannot collide
 *       with pre-seeded pool IDs.</li>
 *   <li>{@code calcShipFee} stays non-throwing: client errors collapse to
 *       {@link LogisticsResultCode#NO_RULE_MATCHED}, unsupported countries map to
 *       {@link LogisticsResultCode#UNSUPPORTED_COUNTRY}, missing inputs to
 *       {@link LogisticsResultCode#INVALID_INPUT}.</li>
 * </ul>
 *
 * <p>Use this class as the template for any future <i>HTTP-backed</i> carrier. Use
 * {@code ChinaPostProvider} as the template for <i>local pool</i> carriers; use
 * {@code UspsProvider} as the template for <i>locally-generated registry</i> carriers.
 */
@Component
public class DhlProvider implements LogisticsProvider {

    public static final String CODE = "DHL";
    public static final long CHANNEL_ID = LogisticsChannelIds.DHL;

    /** Countries the DHL channel is contractually allowed to ship to in this demo. */
    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("US", "DE", "GB");

    private final DhlClient client;
    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public DhlProvider(DhlClient client,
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
                "DHL Express",
                "{\"apiKey\":\"dhl-demo-key\"}"));
    }

    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) {
        String apiKey = requireApiKey(channel);
        String tn = client.createShipment(apiKey);
        if (trackNumberPoolRepository.findByTrackNumber(tn).isPresent()) {
            // Carrier returned a duplicate (vanishingly rare, but the unique index would throw).
            throw new LogisticsException("DHL returned duplicate trackingNumber: " + tn);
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
        Optional<DhlRate> quote = client.quoteRate(stored.get("apiKey"), context.weightGram(), country);
        if (quote.isEmpty()) {
            return new CalcResult(false, null, null, LogisticsResultCode.NO_RULE_MATCHED);
        }
        DhlRate r = quote.get();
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
     * Pull and validate the carrier API key from the channel's stored {@code auth_json}.
     * Throws so {@code allocate*} surfaces HTTP 409 (a missing API key is a config bug,
     * indistinguishable from "channel not properly seeded").
     */
    private String requireApiKey(LogisticsChannel channel) {
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (stored == null || stored.get("apiKey") == null || stored.get("apiKey").isBlank()) {
            throw new LogisticsException(
                    "DHL channel " + channel.getId() + " is missing auth_json.apiKey");
        }
        return stored.get("apiKey");
    }
}
