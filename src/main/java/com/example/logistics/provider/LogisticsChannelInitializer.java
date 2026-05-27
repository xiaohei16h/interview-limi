package com.example.logistics.provider;

import com.example.logistics.entity.LogisticsChannel;
import com.example.logistics.repository.LogisticsChannelRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Startup seeder. Walks every {@link LogisticsProvider} bean, asks for its
 * {@link LogisticsProvider#defaultChannels()}, and inserts any row that does not yet exist in
 * {@code logistics_channel}. Inserts are idempotent — re-running on an already-populated DB
 * is a no-op.
 *
 * <p>This is the single replacement for hand-written {@code INSERT INTO logistics_channel}
 * statements in {@code schema.sql}. Provider authors only declare their seed in their own
 * Java class; this initializer applies it.
 *
 * <p><b>Guard rails (fail-fast on misconfiguration).</b>
 * <ul>
 *   <li>If two providers declare the same {@code ChannelSeed.id}, startup fails with
 *       {@link IllegalStateException} that names both offending providers. This catches the
 *       silent-skip footgun where a copy-pasted provider would otherwise never get its row
 *       written.</li>
 *   <li>If a provider returns an empty {@link LogisticsProvider#defaultChannels()}, a WARN
 *       log is emitted. The contract allows out-of-band channel management, but the warning
 *       surfaces the much more common "forgot to override" case.</li>
 * </ul>
 */
@Component
public class LogisticsChannelInitializer {

    private static final Logger log = LoggerFactory.getLogger(LogisticsChannelInitializer.class);

    private final List<LogisticsProvider> providers;
    private final LogisticsChannelRepository channelRepository;

    public LogisticsChannelInitializer(List<LogisticsProvider> providers,
                                       LogisticsChannelRepository channelRepository) {
        this.providers = providers;
        this.channelRepository = channelRepository;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedChannels() {
        // Walk the providers once and collect every (channelId -> providerCode) declaration.
        // Catch collisions and sentinel/invalid ids BEFORE we start writing, so partial state
        // is impossible.
        Map<Long, String> claimedBy = new HashMap<>();
        for (LogisticsProvider provider : providers) {
            List<ChannelSeed> seeds = provider.defaultChannels();
            if (seeds.isEmpty()) {
                log.warn("Provider {} ({}) returned no defaultChannels() — its channel must be "
                                + "created out-of-band before any RPC can route to it.",
                        provider.providerCode(), provider.getClass().getSimpleName());
                continue;
            }
            for (ChannelSeed seed : seeds) {
                if (seed.id() == null || seed.id() <= 0) {
                    throw new IllegalStateException(
                            "Provider '" + provider.providerCode() + "' ("
                                    + provider.getClass().getSimpleName()
                                    + ") declared a ChannelSeed with non-positive id="
                                    + seed.id() + ". Replace the skeleton sentinel and claim "
                                    + "the next free id in LogisticsChannelIds + provider/AGENTS.md.");
                }
                String previous = claimedBy.putIfAbsent(seed.id(), provider.providerCode());
                if (previous != null && !previous.equals(provider.providerCode())) {
                    throw new IllegalStateException(
                            "channelId " + seed.id() + " is claimed by both providers '"
                                    + previous + "' and '" + provider.providerCode()
                                    + "' — every ChannelSeed.id must be globally unique. See "
                                    + "provider/AGENTS.md for the channelId registry.");
                }
            }
        }

        for (LogisticsProvider provider : providers) {
            for (ChannelSeed seed : provider.defaultChannels()) {
                if (channelRepository.findById(seed.id()).isPresent()) {
                    continue;
                }
                LogisticsChannel row = new LogisticsChannel();
                row.setId(seed.id());
                row.setName(seed.name());
                row.setProviderCode(provider.providerCode());
                row.setAuthJson(seed.authJson());
                channelRepository.save(row);
                log.info("Seeded logistics_channel id={} name={} providerCode={}",
                        seed.id(), seed.name(), provider.providerCode());
            }
        }
    }
}
