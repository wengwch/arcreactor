-- Add the timestamp and per-persistence-ID progress table used by R2DBC projections.
CREATE TABLE IF NOT EXISTS pekko_projection_timestamp_offset_store
(
    projection_name    VARCHAR(255) NOT NULL,
    projection_key     VARCHAR(255) NOT NULL,
    slice              INT          NOT NULL,
    persistence_id     VARCHAR(255) NOT NULL,
    seq_nr             BIGINT       NOT NULL,
    timestamp_offset   TIMESTAMP(6) NOT NULL,
    timestamp_consumed TIMESTAMP(6) NOT NULL,
    PRIMARY KEY (slice, projection_name, timestamp_offset, persistence_id, seq_nr)
) ENGINE = InnoDB;
