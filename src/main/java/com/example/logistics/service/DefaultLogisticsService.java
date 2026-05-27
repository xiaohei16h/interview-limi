package com.example.logistics.service;

import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.entity.LogisticsChannel;
import com.example.logistics.exception.LogisticsException;
import com.example.logistics.provider.LogisticsProvider;
import com.example.logistics.provider.LogisticsResultCode;
import com.example.logistics.repository.LogisticsChannelRepository;
import com.example.logistics.repository.TrackNumberPoolRepository;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Channel-aware router. Resolves each call to a concrete {@link LogisticsProvider}
 * by reading {@code logistics_channel.provider_code} and dispatching to the bean
 * whose {@link LogisticsProvider#providerCode()} matches.
 *
 * <p>This class deliberately contains no carrier business logic. To support a new
 * carrier add a new {@link LogisticsProvider} bean — no changes here are required.
 */
@Service
public class DefaultLogisticsService implements LogisticsService {

    private final Map<String, LogisticsProvider> providers;
    private final LogisticsChannelRepository channelRepository;
    private final TrackNumberPoolRepository trackNumberPoolRepository;

    public DefaultLogisticsService(List<LogisticsProvider> providerList,
                                   LogisticsChannelRepository channelRepository,
                                   TrackNumberPoolRepository trackNumberPoolRepository) {
        this.providers = providerList.stream()
                .collect(Collectors.collectingAndThen(
                        Collectors.toMap(
                                LogisticsProvider::providerCode,
                                Function.identity(),
                                DefaultLogisticsService::failOnDuplicateProviderCode),
                        Collections::unmodifiableMap));
        this.channelRepository = channelRepository;
        this.trackNumberPoolRepository = trackNumberPoolRepository;
    }

    private static LogisticsProvider failOnDuplicateProviderCode(LogisticsProvider a, LogisticsProvider b) {
        throw new IllegalStateException(
                "duplicate providerCode '" + a.providerCode() + "' declared by "
                        + a.getClass().getName() + " and " + b.getClass().getName()
                        + " — providerCode() must be unique across every @Component provider bean");
    }

    @Override
    public TrackNumber allocateTrackNumber(Long channelId) {
        LogisticsChannel channel = requireChannel(channelId);
        return resolveProvider(channel).allocateTrackNumber(channel);
    }

    @Override
    public Label allocateLabel(TrackNumber trackNumber) {
        if (trackNumber == null
                || trackNumber.trackNumber() == null
                || trackNumber.trackNumber().isBlank()) {
            throw new LogisticsException("invalid track number");
        }
        Long channelId = trackNumberPoolRepository
                .findByTrackNumber(trackNumber.trackNumber())
                .map(row -> row.getChannelId())
                .orElseThrow(() -> new LogisticsException(
                        "unknown track number: " + trackNumber.trackNumber()));
        LogisticsChannel channel = requireChannel(channelId);
        return resolveProvider(channel).allocateLabel(channel, trackNumber);
    }

    @Override
    public CalcResult calcShipFee(CalcContext context) {
        if (context == null || context.channelId() == null) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        LogisticsChannel channel = channelRepository.findById(context.channelId()).orElse(null);
        if (channel == null) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        LogisticsProvider provider = providers.get(channel.getProviderCode());
        if (provider == null) {
            return new CalcResult(false, null, null, LogisticsResultCode.INVALID_INPUT);
        }
        return provider.calcShipFee(channel, context);
    }

    @Override
    public boolean checkAuth(String authJson) {
        if (authJson == null || authJson.isBlank()) {
            return false;
        }
        for (LogisticsChannel channel : channelRepository.findAll()) {
            LogisticsProvider provider = providers.get(channel.getProviderCode());
            if (provider != null && provider.checkAuth(channel, authJson)) {
                return true;
            }
        }
        return false;
    }

    private LogisticsChannel requireChannel(Long channelId) {
        if (channelId == null) {
            throw new LogisticsException("channelId is required");
        }
        return channelRepository.findById(channelId)
                .orElseThrow(() -> new LogisticsException("unknown channel: " + channelId));
    }

    private LogisticsProvider resolveProvider(LogisticsChannel channel) {
        LogisticsProvider provider = providers.get(channel.getProviderCode());
        if (provider == null) {
            throw new LogisticsException(
                    "no provider registered for code: " + channel.getProviderCode());
        }
        return provider;
    }
}
