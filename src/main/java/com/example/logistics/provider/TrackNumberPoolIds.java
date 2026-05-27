package com.example.logistics.provider;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Row-id generator for the registry-on-allocate patterns (B and C). Centralises the
 * "{@code [10^9, Long.MAX_VALUE)}" convention so providers cannot drift from it.
 *
 * <p><b>Why a range, not an auto-id?</b> The {@code track_number_pool} table is shared with
 * pre-seeded pool rows (Pattern A) whose ids are small contiguous integers declared in each
 * provider's {@code @EventListener}. Generated row ids stay in the high range so they cannot
 * collide as the pool grows.
 *
 * <p>Use from any provider that writes its own {@code track_number_pool} row:
 * <pre>{@code
 * TrackNumberPool row = new TrackNumberPool();
 * row.setId(TrackNumberPoolIds.generateRegistryId());
 * ...
 * }</pre>
 */
public final class TrackNumberPoolIds {

    /** Lower bound (inclusive) for generated registry-pattern row ids. */
    public static final long REGISTRY_ID_FLOOR = 1_000_000_000L;

    private TrackNumberPoolIds() {
    }

    /**
     * @return a positive long in {@code [REGISTRY_ID_FLOOR, Long.MAX_VALUE)}, never colliding
     *         with pre-seeded pool ids (which are small contiguous integers).
     */
    public static long generateRegistryId() {
        return ThreadLocalRandom.current().nextLong(REGISTRY_ID_FLOOR, Long.MAX_VALUE);
    }
}
