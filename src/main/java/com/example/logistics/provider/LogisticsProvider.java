package com.example.logistics.provider;

import com.example.logistics.dto.CalcContext;
import com.example.logistics.dto.CalcResult;
import com.example.logistics.dto.Label;
import com.example.logistics.dto.TrackNumber;
import com.example.logistics.entity.LogisticsChannel;
import com.example.logistics.exception.LogisticsException;

import java.util.List;

/**
 * Per-carrier implementation of the four logistics primitives, plus the channel-seed contract
 * used at startup. See {@code provider/AGENTS.md} for the full add-a-provider guide.
 *
 * <p><b>Lifecycle.</b> A provider is a Spring {@code @Component}. The router
 * ({@code DefaultLogisticsService}) collects every {@code LogisticsProvider} bean into a
 * {@code Map<providerCode, provider>} at startup and dispatches each call by reading
 * {@code LogisticsChannel.providerCode}. To support a new carrier you only add a bean — no
 * router edits, no schema edits.
 *
 * <p><b>Error model.</b> {@link #allocateTrackNumber} and {@link #allocateLabel} may throw
 * {@link LogisticsException} (surfaces as HTTP 409). {@link #calcShipFee} and
 * {@link #checkAuth} <i>never</i> throw — return an unsuccessful envelope or {@code false}
 * instead, so the client sees a structured failure rather than 409.
 */
public interface LogisticsProvider {

    /**
     * Stable carrier identifier stored in {@code logistics_channel.provider_code}. Uppercase,
     * unique across every provider bean. Two beans returning the same value will cause Spring
     * to fail startup (duplicate map key).
     */
    String providerCode();

    /**
     * Issue a tracking number for {@code channel} and ensure it can be looked back up.
     *
     * <p><b>Pool contract.</b> The router resolves {@code trackNumber → channelId} for
     * {@link #allocateLabel} via {@code TrackNumberPoolRepository.findByTrackNumber}. Every
     * tracking number this method returns <b>must</b> have a corresponding row in
     * {@code track_number_pool} with the right {@code channel_id}, or {@code allocateLabel}
     * will throw {@code unknown track number}.
     *
     * <p>Two accepted patterns:
     * <ul>
     *   <li><b>Pre-seeded pool</b> — seed rows with {@code allocated=false}, flip on allocate
     *       (see {@code ChinaPostProvider}). Use for vendor-issued batched numbers.</li>
     *   <li><b>Registry-on-allocate</b> — generate the number, insert a row with
     *       {@code allocated=true}, pick row IDs in the {@code [10^9, Long.MAX_VALUE)} range
     *       so they cannot collide with pre-seeded pool IDs (see {@code UspsProvider}). Use
     *       for carrier-API-generated numbers.</li>
     * </ul>
     *
     * @throws LogisticsException if no tracking number can be issued (pool exhausted, API
     *         failure, repeated ID collisions, etc.)
     */
    TrackNumber allocateTrackNumber(LogisticsChannel channel) throws LogisticsException;

    /**
     * Produce a printable label URL for an already-allocated track number. May call the
     * carrier API.
     *
     * @throws LogisticsException if the carrier rejects the track number or label generation
     *         fails. The router will not call this method for an unknown track number — it
     *         pre-resolves the channel via {@code TrackNumberPoolRepository}.
     */
    Label allocateLabel(LogisticsChannel channel, TrackNumber trackNumber) throws LogisticsException;

    /**
     * Estimate the shipping fee. <b>Never throws.</b> On failure, return a
     * {@code CalcResult} with {@code success=false} and one of the
     * {@link LogisticsResultCode} values.
     */
    CalcResult calcShipFee(LogisticsChannel channel, CalcContext context);

    /**
     * Validate the supplied {@code authJson} against the credentials stored in {@code channel}.
     * <b>Never throws.</b> Return {@code false} for malformed input, missing keys, or
     * mismatched values. Use {@link AuthJsons#parse(String)} to parse both sides.
     */
    boolean checkAuth(LogisticsChannel channel, String authJson);

    /**
     * Channel rows to seed on startup. The {@link LogisticsChannelInitializer} inserts each
     * row that does not yet exist, using {@link #providerCode()} for the
     * {@code provider_code} column.
     *
     * <p>Override to return at least one {@link ChannelSeed} so the channel actually exists
     * in {@code logistics_channel} for tests and demos. Return {@link List#of()} only if
     * channels are managed entirely out-of-band (e.g. created by an admin API).
     */
    default List<ChannelSeed> defaultChannels() {
        return List.of();
    }
}
