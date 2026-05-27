package com.example.logistics.provider;

/**
 * Declarative description of a {@code logistics_channel} row a provider wants to exist at
 * startup. Returned from {@link LogisticsProvider#defaultChannels()}; inserted idempotently
 * by {@link LogisticsChannelInitializer}.
 *
 * <p>The {@code providerCode} column of the inserted row is taken from
 * {@link LogisticsProvider#providerCode()}, so it is not part of this record.
 *
 * @param id        the {@code logistics_channel.id} to use. Must not collide with any other
 *                  provider's seed id. Current allocations: 1 = ChinaPost, 2 = USPS.
 * @param name      human-readable channel name shown in admin UIs.
 * @param authJson  per-provider JSON shape stored in {@code logistics_channel.auth_json};
 *                  used by {@link LogisticsProvider#checkAuth(com.example.logistics.entity.LogisticsChannel, String)}.
 */
public record ChannelSeed(Long id, String name, String authJson) {
}
