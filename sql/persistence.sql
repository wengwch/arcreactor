CREATE TABLE IF NOT EXISTS pekko_event_journal
(
    slice              INT          NOT NULL,
    entity_type        VARCHAR(255) NOT NULL,
    persistence_id     VARCHAR(255) NOT NULL,
    seq_nr             BIGINT       NOT NULL,
    db_timestamp       TIMESTAMP(6) NOT NULL,
    event_ser_id       INT          NOT NULL,
    event_ser_manifest VARCHAR(255) NOT NULL,
    event_payload      LONGBLOB     NOT NULL,
    deleted            BOOLEAN      NOT NULL DEFAULT FALSE,
    writer             VARCHAR(255) NOT NULL,
    adapter_manifest   VARCHAR(255),
    tags               VARCHAR(255),
    meta_ser_id        INT,
    meta_ser_manifest  VARCHAR(255),
    meta_payload       LONGBLOB,
    PRIMARY KEY (persistence_id, seq_nr),
    INDEX pekko_event_journal_slice_idx (slice, entity_type, db_timestamp, seq_nr)
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS pekko_snapshot
(
    slice             INT          NOT NULL,
    entity_type       VARCHAR(255) NOT NULL,
    persistence_id    VARCHAR(255) PRIMARY KEY,
    seq_nr            BIGINT       NOT NULL,
    write_timestamp   BIGINT       NOT NULL,
    ser_id            INT          NOT NULL,
    ser_manifest      VARCHAR(255) NOT NULL,
    snapshot          LONGBLOB     NOT NULL,
    meta_ser_id       INT,
    meta_ser_manifest VARCHAR(255),
    meta_payload      LONGBLOB
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS pekko_projection_offset_store
(
    projection_name VARCHAR(255) NOT NULL,
    projection_key  VARCHAR(255) NOT NULL,
    current_offset  VARCHAR(255) NOT NULL,
    manifest        VARCHAR(255) NOT NULL,
    mergeable       BOOLEAN      NOT NULL,
    last_updated    BIGINT       NOT NULL,
    PRIMARY KEY (projection_name, projection_key),
    INDEX projection_name_index (projection_name)
) ENGINE = InnoDB;

CREATE TABLE IF NOT EXISTS pekko_projection_management
(
    projection_name VARCHAR(255) NOT NULL,
    projection_key  VARCHAR(255) NOT NULL,
    paused          BOOLEAN      NOT NULL,
    last_updated    BIGINT       NOT NULL,
    PRIMARY KEY (projection_name, projection_key)
) ENGINE = InnoDB;

-- R2DBC projections track timestamp progress and per-persistence-ID sequence numbers.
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
