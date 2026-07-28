
package com.example.logistics.provider.limi;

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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Component
public class LimiProvider implements LogisticsProvider {

    public static final String CODE = "LIMI";

    public static final long CHANNEL_ID = LogisticsChannelIds.LIMI;

    private static final Set<String> SUPPORTED_COUNTRIES = Set.of("CN", "US", "GB");

    private final LimiClient client;
    private final TrackNumberPoolRepository trackNumberPoolRepository;
    private final String seedUserToken;
    private final String seedDeveloperToken;

    public LimiProvider(
            LimiClient client,
            TrackNumberPoolRepository trackNumberPoolRepository,
            @Value("${logistics.limi.user-token:limi-demo-user-token}") String seedUserToken,
            @Value("${logistics.limi.developer-token:limi-demo-developer-token}") String seedDeveloperToken) {
        this.client = client;
        this.trackNumberPoolRepository = trackNumberPoolRepository;
        this.seedUserToken = seedUserToken;
        this.seedDeveloperToken = seedDeveloperToken;
    }

    @Override
    public String providerCode() {
        return CODE;
    }

    @Override
    public List<ChannelSeed> defaultChannels() {
        return List.of(new ChannelSeed(
                CHANNEL_ID,
                "Limi Carrier",
                authJson(seedUserToken, seedDeveloperToken)));
    }

    @Override
    @Transactional
    public TrackNumber allocateTrackNumber(LogisticsChannel channel) throws LogisticsException {
        LimiCredentials credentials = requireCredentials(channel);
        String tn = client.createShipment(credentials.userToken(), credentials.developerToken());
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
        LimiCredentials credentials = requireCredentials(channel);
        return new Label(client.fetchLabel(
                credentials.userToken(), credentials.developerToken(), trackNumber.trackNumber()));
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
        LimiCredentials credentials = credentialsFrom(stored);
        if (credentials == null) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        Optional<LimiRate> quote = client.quoteRate(
                credentials.userToken(), credentials.developerToken(), context.weightGram(), country);
        if (quote.isEmpty()) {
            return new CalcResult(false, null, null, LogisticsResultCode.NO_RULE_MATCHED);
        }
        LimiRate r = quote.get();
        return new CalcResult(true, r.fee(), r.currencyCode(), LogisticsResultCode.SUCCESS);
    }

    @Override
    public boolean checkAuth(LogisticsChannel channel, String authJson) {
        Map<String, String> incoming = AuthJsons.parse(authJson);
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        if (incoming == null || stored == null) {
            return false;
        }
        LimiCredentials incomingCredentials = credentialsFrom(incoming);
        LimiCredentials storedCredentials = credentialsFrom(stored);
        return incomingCredentials != null && incomingCredentials.equals(storedCredentials);
    }

    private LimiCredentials requireCredentials(LogisticsChannel channel) {
        Map<String, String> stored = AuthJsons.parse(channel.getAuthJson());
        LimiCredentials credentials = credentialsFrom(stored);
        if (credentials == null) {
            throw new LogisticsException(
                    CODE + " channel " + channel.getId()
                            + " is missing auth_json.userToken or auth_json.developerToken");
        }
        return credentials;
    }

    private LimiCredentials credentialsFrom(Map<String, String> auth) {
        if (auth == null) {
            return null;
        }
        String userToken = auth.get("userToken");
        String developerToken = auth.get("developerToken");
        if (userToken == null || userToken.isBlank()
                || developerToken == null || developerToken.isBlank()) {
            return null;
        }
        return new LimiCredentials(userToken, developerToken);
    }

    private String authJson(String userToken, String developerToken) {
        return "{\"userToken\":\"" + escapeJson(userToken)
                + "\",\"developerToken\":\"" + escapeJson(developerToken) + "\"}";
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private record LimiCredentials(String userToken, String developerToken) {
    }
}
