-- DDL only. All per-provider seed data lives in Java:
--   * Channels:        LogisticsProvider.defaultChannels() + LogisticsChannelInitializer.
--   * Track-pool rows: each provider's own @EventListener(ApplicationReadyEvent.class).
--   * Fee rules:       each provider's own @EventListener(ApplicationReadyEvent.class).
-- See src/main/java/com/example/logistics/provider/AGENTS.md.

CREATE TABLE IF NOT EXISTS logistics_channel (
    id            BIGINT       PRIMARY KEY,
    name          VARCHAR(64)  NOT NULL,
    provider_code VARCHAR(32)  NOT NULL DEFAULT 'CHINA_POST',
    auth_json     VARCHAR(512)
);

-- Migration for pre-existing H2 file databases created before provider_code was introduced.
ALTER TABLE logistics_channel ADD COLUMN IF NOT EXISTS provider_code VARCHAR(32) NOT NULL DEFAULT 'CHINA_POST';

CREATE TABLE IF NOT EXISTS track_number_pool (
    id           BIGINT       PRIMARY KEY,
    channel_id   BIGINT       NOT NULL,
    track_number VARCHAR(64)  NOT NULL UNIQUE,
    allocated    BOOLEAN      NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS ship_fee_rule (
    id             BIGINT        PRIMARY KEY,
    channel_id     BIGINT        NOT NULL,
    target_country VARCHAR(8)    NOT NULL,
    weight_lower_g DOUBLE        NOT NULL,
    weight_upper_g DOUBLE        NOT NULL,
    fee            DECIMAL(10,2) NOT NULL,
    currency_code  VARCHAR(8)    NOT NULL DEFAULT 'USD'
);
