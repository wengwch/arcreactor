-- Existing-database migration: application and Pekko time columns become UTC DATETIME(6).
-- This file is an operator-run migration, not application startup SQL. Do not run it on
-- a new database created from the current schema: those columns are already DATETIME(6).
--
-- BEFORE RUNNING:
-- 1. Select the application database; use a dedicated MySQL 8 connection with autocommit ON.
--    Stop every application node, projection and other writer, and verify a restorable backup.
--    DDL commits implicitly. Do not wrap this file in a transaction or use a client --force option.
-- 2. Confirm the actual historical meaning of EACH expected_maintenance_time column.
--    Fill in the two source UTC offsets below explicitly, including +00:00 for UTC/empty columns.
--    These parameters describe existing data, not the old JDBC configuration by assumption.
--    Mixed offsets or daylight-saving-dependent historical values require a separate reviewed
--    conversion before using this script. One fixed offset cannot describe such a column.
-- 3. Review the allowlist and the generated ALTER definitions. Missing/unexpected columns abort.
--    Existing NULL/default/ON UPDATE/comment attributes are read from information_schema and kept.
-- 4. Deploy UTC JDBC and R2DBC/session settings together before allowing writes again.
--
-- RESTART / RERUN:
-- The two DATETIME conversions and their completion marker commit in one InnoDB transaction.
-- Later TIMESTAMP -> DATETIME DDL is resumable: already converted columns are skipped.
-- Reruns must supply the SAME source offsets. A completed migration is a no-op.
-- Do not delete or edit _arcreactor_utc_datetime_migration to force a rerun: that could apply
-- the historical offset twice. A restore must restore the data AND this marker consistently.
-- Existing DATETIME replacements for original TIMESTAMP columns without a marker are rejected;
-- they require review of how they were converted. BIGINT epoch fields are deliberately untouched.
-- No stored maintenance values, event payloads, snapshot payloads or sequence numbers are printed.

SET @utc_datetime_migration_confirmation = NULL;
-- Required exact value after stopping writers and verifying the backup:
-- SET @utc_datetime_migration_confirmation = 'WRITES_STOPPED_AND_BACKUP_VERIFIED';
SET @hypervisor_maintenance_source_utc_offset = NULL; -- e.g. '+08:00' or '+00:00'; never inferred
SET @instance_maintenance_source_utc_offset = NULL;   -- independently verified; may differ

DROP PROCEDURE IF EXISTS migrate_time_columns_to_utc_datetime;
DELIMITER $$
CREATE PROCEDURE migrate_time_columns_to_utc_datetime(
    IN p_confirmation VARCHAR(128),
    IN p_hypervisor_source_offset VARCHAR(16),
    IN p_instance_source_offset VARCHAR(16)
)
migration: BEGIN
    DECLARE v_schema VARCHAR(64);
    DECLARE v_lock_name VARCHAR(64);
    DECLARE v_locked INT DEFAULT 0;
    DECLARE v_prepared BOOLEAN DEFAULT FALSE;
    DECLARE v_in_conversion_transaction BOOLEAN DEFAULT FALSE;
    DECLARE v_original_time_zone VARCHAR(64);
    DECLARE v_original_group_concat_max_len BIGINT UNSIGNED;
    DECLARE v_hypervisor_minutes INT;
    DECLARE v_instance_minutes INT;
    DECLARE v_stored_hypervisor_offset CHAR(6);
    DECLARE v_stored_instance_offset CHAR(6);
    DECLARE v_converted_at DATETIME(6);
    DECLARE v_completed_at DATETIME(6);
    DECLARE v_marker_exists INT DEFAULT 0;
    DECLARE v_invalid BIGINT DEFAULT 0;
    DECLARE v_table VARCHAR(64);
    DECLARE v_previous_table VARCHAR(64) DEFAULT '';
    DECLARE v_alter LONGTEXT;
    DECLARE v_migration_key VARCHAR(64) DEFAULT '2026-12-11-utc-datetime-v1';

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        IF v_in_conversion_transaction THEN
            ROLLBACK;
        END IF;
        IF v_prepared THEN
            DEALLOCATE PREPARE arcreactor_utc_ddl;
        END IF;
        SET @arcreactor_utc_ddl = NULL;
        DROP TEMPORARY TABLE IF EXISTS _arcreactor_utc_time_columns;
        IF v_original_time_zone IS NOT NULL THEN
            SET SESSION time_zone = v_original_time_zone;
        END IF;
        IF v_original_group_concat_max_len IS NOT NULL THEN
            SET SESSION group_concat_max_len = v_original_group_concat_max_len;
        END IF;
        IF v_locked = 1 THEN
            DO RELEASE_LOCK(v_lock_name);
        END IF;
        RESIGNAL;
    END;

    SET v_original_time_zone = @@session.time_zone;
    SET v_original_group_concat_max_len = @@session.group_concat_max_len;
    SET v_schema = DATABASE();
    IF v_schema IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Select the application database before running this migration';
    END IF;
    IF p_confirmation IS NULL OR BINARY p_confirmation <> BINARY 'WRITES_STOPPED_AND_BACKUP_VERIFIED' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Explicit stopped-writers and verified-backup confirmation is required';
    END IF;
    IF @@session.autocommit <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Use a dedicated connection with autocommit ON and no open transaction';
    END IF;
    IF FIND_IN_SET('NO_BACKSLASH_ESCAPES', @@session.sql_mode) > 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Use a dedicated connection without NO_BACKSLASH_ESCAPES for metadata quoting';
    END IF;
    IF p_hypervisor_source_offset IS NULL OR p_instance_source_offset IS NULL
       OR CHAR_LENGTH(p_hypervisor_source_offset) <> 6 OR CHAR_LENGTH(p_instance_source_offset) <> 6
       OR p_hypervisor_source_offset NOT REGEXP '^([+-](0[0-9]|1[0-3]):[0-5][0-9]|[+]14:00)$'
       OR p_instance_source_offset NOT REGEXP '^([+-](0[0-9]|1[0-3]):[0-5][0-9]|[+]14:00)$' THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Specify each historical maintenance UTC offset explicitly, from -13:59 through +14:00';
    END IF;
    SET v_hypervisor_minutes = IF(LEFT(p_hypervisor_source_offset, 1) = '-', -1, 1)
        * (CAST(SUBSTRING(p_hypervisor_source_offset, 2, 2) AS SIGNED) * 60
           + CAST(SUBSTRING(p_hypervisor_source_offset, 5, 2) AS SIGNED));
    SET v_instance_minutes = IF(LEFT(p_instance_source_offset, 1) = '-', -1, 1)
        * (CAST(SUBSTRING(p_instance_source_offset, 2, 2) AS SIGNED) * 60
           + CAST(SUBSTRING(p_instance_source_offset, 5, 2) AS SIGNED));

    SET v_lock_name = CONCAT('arc:utc-datetime:', LEFT(SHA2(v_schema, 256), 32));
    SET v_locked = GET_LOCK(v_lock_name, 0);
    IF v_locked IS NULL OR v_locked <> 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Another UTC DATETIME migration holds the database migration lock';
    END IF;
    SET SESSION time_zone = '+00:00';
    SET SESSION group_concat_max_len = 1048576;

    DROP TEMPORARY TABLE IF EXISTS _arcreactor_utc_time_columns;
    CREATE TEMPORARY TABLE _arcreactor_utc_time_columns (
        table_name VARCHAR(64) NOT NULL,
        column_name VARCHAR(64) NOT NULL,
        legacy_datetime BOOLEAN NOT NULL,
        PRIMARY KEY (table_name, column_name)
    ) ENGINE = MEMORY;
    INSERT INTO _arcreactor_utc_time_columns (table_name, column_name, legacy_datetime) VALUES
    ('hypervisor_host', 'expected_maintenance_time', 1),
    ('hypervisor_host', 'updated_at', 0),
    ('image', 'created_at', 0),
    ('pekko_event_journal', 'db_timestamp', 0),
    ('pekko_projection_timestamp_offset_store', 'timestamp_offset', 0),
    ('pekko_projection_timestamp_offset_store', 'timestamp_consumed', 0),
    ('user_cluster_project', 'created_at', 0),
    ('user_cluster_project', 'updated_at', 0),
    ('user_region_share', 'created_at', 0),
    ('user_region_share', 'updated_at', 0),
    ('user_region_network', 'created_at', 0),
    ('user_region_network', 'updated_at', 0),
    ('user_region_router', 'created_at', 0),
    ('user_region_router', 'updated_at', 0),
    ('instance_view', 'expected_maintenance_time', 1),
    ('instance_view', 'failed_at', 0),
    ('instance_view', 'deleted_at', 0),
    ('instance_view', 'created_at', 0),
    ('instance_view', 'updated_at', 0),
    ('instance_qos_record', 'expires_at', 0),
    ('instance_qos_record', 'switched_at', 0),
    ('instance_qos_record', 'created_at', 0),
    ('instance_qos_record', 'updated_at', 0),
    ('instance_qos_record', 'cancelled_at', 0),
    ('instance_qos_record', 'expired_at', 0),
    ('instance_current_qos', 'expires_at', 0),
    ('instance_current_qos', 'switched_at', 0),
    ('instance_current_qos', 'created_at', 0),
    ('instance_current_qos', 'updated_at', 0),
    ('port_forwarding', 'created_at', 0),
    ('port_forwarding', 'updated_at', 0),
    ('port_forwarding', 'deleted_at', 0),
    ('lease_view', 'current_starts_at', 0),
    ('lease_view', 'current_ends_at', 0),
    ('lease_view', 'last_period_ends_at', 0),
    ('lease_view', 'pending_starts_at', 0),
    ('lease_view', 'terminated_at', 0),
    ('lease_view', 'next_action_at', 0),
    ('lease_view', 'created_at', 0),
    ('lease_view', 'updated_at', 0),
    ('order_view', 'period_starts_at', 0),
    ('order_view', 'period_ends_at', 0),
    ('order_view', 'period_actual_ends_at', 0),
    ('order_view', 'updated_at', 0),
    ('trial_voucher', 'created_at', 0),
    ('trial_voucher', 'expires_at', 0),
    ('trial_voucher', 'locked_at', 0),
    ('trial_voucher', 'used_at', 0);

    -- This explicit allowlist protects unrelated tables in a shared database.
    SELECT COUNT(*) INTO v_invalid
    FROM _arcreactor_utc_time_columns target
    LEFT JOIN information_schema.columns column_info
      ON column_info.table_schema = v_schema
     AND column_info.table_name = target.table_name
     AND column_info.column_name = target.column_name
    WHERE column_info.column_name IS NULL
       OR column_info.data_type NOT IN ('timestamp', 'datetime')
       OR column_info.datetime_precision <> 6
       OR COALESCE(column_info.generation_expression, '') <> ''
       OR (target.legacy_datetime = 1 AND column_info.data_type <> 'datetime');
    IF v_invalid <> 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A required time column is missing or has an unexpected type, precision or generated definition';
    END IF;
    SELECT COUNT(*) INTO v_invalid
    FROM (SELECT DISTINCT table_name FROM _arcreactor_utc_time_columns) target
    JOIN information_schema.tables table_info
      ON table_info.table_schema = v_schema AND table_info.table_name = target.table_name
    WHERE COALESCE(table_info.engine, '') <> 'InnoDB' OR table_info.table_type <> 'BASE TABLE';
    IF v_invalid <> 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'All migration target tables must use InnoDB';
    END IF;
    SELECT COUNT(*) INTO v_invalid
    FROM information_schema.triggers
    WHERE trigger_schema = v_schema
      AND event_object_table IN ('hypervisor_host', 'instance_view')
      AND event_manipulation = 'UPDATE';
    IF v_invalid <> 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Review UPDATE triggers on maintenance tables before converting historical values';
    END IF;

    CREATE TABLE IF NOT EXISTS _arcreactor_utc_datetime_migration (
        migration_key VARCHAR(64) NOT NULL PRIMARY KEY,
        hypervisor_source_utc_offset CHAR(6) NOT NULL,
        instance_source_utc_offset CHAR(6) NOT NULL,
        started_at DATETIME(6) NOT NULL,
        maintenance_converted_at DATETIME(6) NULL,
        completed_at DATETIME(6) NULL
    ) ENGINE = InnoDB;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.tables
        WHERE table_schema = v_schema AND table_name = '_arcreactor_utc_datetime_migration'
          AND engine = 'InnoDB' AND table_type = 'BASE TABLE'
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'The migration marker table must use InnoDB';
    END IF;
    SELECT COUNT(*) INTO v_marker_exists
    FROM _arcreactor_utc_datetime_migration WHERE migration_key = v_migration_key;
    IF v_marker_exists = 0 THEN
        SELECT COUNT(*) INTO v_invalid
        FROM _arcreactor_utc_time_columns target
        JOIN information_schema.columns column_info
          ON column_info.table_schema = v_schema
         AND column_info.table_name = target.table_name
         AND column_info.column_name = target.column_name
        WHERE target.legacy_datetime = 0 AND column_info.data_type = 'datetime';
        IF v_invalid <> 0 THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Existing DATETIME replacements without this migration marker need manual provenance review';
        END IF;
        INSERT INTO _arcreactor_utc_datetime_migration (
            migration_key, hypervisor_source_utc_offset, instance_source_utc_offset, started_at
        ) VALUES (v_migration_key, p_hypervisor_source_offset, p_instance_source_offset, UTC_TIMESTAMP(6));
    END IF;
    SELECT hypervisor_source_utc_offset, instance_source_utc_offset,
           maintenance_converted_at, completed_at
      INTO v_stored_hypervisor_offset, v_stored_instance_offset, v_converted_at, v_completed_at
    FROM _arcreactor_utc_datetime_migration WHERE migration_key = v_migration_key;
    IF BINARY v_stored_hypervisor_offset <> BINARY p_hypervisor_source_offset
       OR BINARY v_stored_instance_offset <> BINARY p_instance_source_offset THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Source offsets differ from the persisted migration marker; do not re-interpret historical data';
    END IF;

    IF v_completed_at IS NULL THEN
        IF v_converted_at IS NULL THEN
            START TRANSACTION;
            SET v_in_conversion_transaction = TRUE;
            -- TIMESTAMPADD avoids CONVERT_TZ's version/platform-dependent epoch range.
            -- Check every non-null value before either table is changed; arithmetic overflow
            -- or invalid legacy dates cause this transaction to roll back.
            SELECT COUNT(*) INTO v_invalid
            FROM hypervisor_host
            WHERE expected_maintenance_time IS NOT NULL
              AND (TIMESTAMPADD(MINUTE, -v_hypervisor_minutes, expected_maintenance_time) IS NULL
                OR TIMESTAMPADD(MINUTE, -v_hypervisor_minutes, expected_maintenance_time) < '1000-01-01 00:00:00.000000'
                OR TIMESTAMPADD(MINUTE, -v_hypervisor_minutes, expected_maintenance_time) > '9999-12-31 23:59:59.999999');
            IF v_invalid <> 0 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'A hypervisor maintenance value cannot be represented as UTC DATETIME(6)';
            END IF;
            SELECT COUNT(*) INTO v_invalid
            FROM instance_view
            WHERE expected_maintenance_time IS NOT NULL
              AND (TIMESTAMPADD(MINUTE, -v_instance_minutes, expected_maintenance_time) IS NULL
                OR TIMESTAMPADD(MINUTE, -v_instance_minutes, expected_maintenance_time) < '1000-01-01 00:00:00.000000'
                OR TIMESTAMPADD(MINUTE, -v_instance_minutes, expected_maintenance_time) > '9999-12-31 23:59:59.999999');
            IF v_invalid <> 0 THEN
                SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'An instance maintenance value cannot be represented as UTC DATETIME(6)';
            END IF;
            UPDATE hypervisor_host
            SET expected_maintenance_time = TIMESTAMPADD(MINUTE, -v_hypervisor_minutes, expected_maintenance_time),
                updated_at = updated_at
            WHERE expected_maintenance_time IS NOT NULL;
            UPDATE instance_view
            SET expected_maintenance_time = TIMESTAMPADD(MINUTE, -v_instance_minutes, expected_maintenance_time),
                created_at = created_at, updated_at = updated_at, failed_at = failed_at, deleted_at = deleted_at
            WHERE expected_maintenance_time IS NOT NULL;
            UPDATE _arcreactor_utc_datetime_migration
            SET maintenance_converted_at = UTC_TIMESTAMP(6)
            WHERE migration_key = v_migration_key;
            COMMIT;
            SET v_in_conversion_transaction = FALSE;
        END IF;

        -- Do not hold a cursor across ALTER TABLE implicit commits. Build one ALTER per table,
        -- using only columns that are still TIMESTAMP. A partially completed run can resume.
        table_loop: LOOP
            SELECT MIN(table_name) INTO v_table
            FROM _arcreactor_utc_time_columns WHERE table_name > v_previous_table;
            IF v_table IS NULL THEN
                LEAVE table_loop;
            END IF;
            SELECT GROUP_CONCAT(
                CONCAT('MODIFY COLUMN `', column_info.column_name, '` DATETIME(6)',
                    IF(column_info.is_nullable = 'YES', ' NULL', ' NOT NULL'),
                    CASE
                        WHEN column_info.column_default IS NULL THEN
                            IF(column_info.is_nullable = 'YES', ' DEFAULT NULL', '')
                        WHEN LOWER(column_info.column_default) REGEXP '^current_timestamp([(][0-6][)])?$' THEN
                            CONCAT(' DEFAULT ', column_info.column_default)
                        WHEN LOCATE('DEFAULT_GENERATED', column_info.extra) > 0 THEN
                            CONCAT(' DEFAULT (', column_info.column_default, ')')
                        ELSE CONCAT(' DEFAULT ', QUOTE(column_info.column_default))
                    END,
                    IF(TRIM(REPLACE(column_info.extra, 'DEFAULT_GENERATED', '')) = '', '',
                        CONCAT(' ', TRIM(REPLACE(column_info.extra, 'DEFAULT_GENERATED', '')))),
                    ' COMMENT ', QUOTE(column_info.column_comment))
                ORDER BY column_info.ordinal_position SEPARATOR ',\n    '
            ) INTO v_alter
            FROM _arcreactor_utc_time_columns target
            JOIN information_schema.columns column_info
              ON column_info.table_schema = v_schema
             AND column_info.table_name = target.table_name
             AND column_info.column_name = target.column_name
            WHERE target.table_name = v_table AND column_info.data_type = 'timestamp';
            IF v_alter IS NOT NULL THEN
                SET @arcreactor_utc_ddl = CONCAT('ALTER TABLE `', REPLACE(v_schema, '`', '``'),
                    '`.`', v_table, '`\n    ', v_alter);
                PREPARE arcreactor_utc_ddl FROM @arcreactor_utc_ddl;
                SET v_prepared = TRUE;
                EXECUTE arcreactor_utc_ddl;
                DEALLOCATE PREPARE arcreactor_utc_ddl;
                SET v_prepared = FALSE;
            END IF;
            SET v_previous_table = v_table;
        END LOOP;
    END IF;
    -- Recheck even when a completion marker exists, so manual schema changes cannot be hidden.
    SELECT COUNT(*) INTO v_invalid
    FROM _arcreactor_utc_time_columns target
    JOIN information_schema.columns column_info
      ON column_info.table_schema = v_schema
     AND column_info.table_name = target.table_name
     AND column_info.column_name = target.column_name
    WHERE column_info.data_type <> 'datetime' OR column_info.datetime_precision <> 6;
    IF v_invalid <> 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Some target columns are not DATETIME(6); leave writers stopped and review';
    END IF;
    IF v_completed_at IS NULL THEN
        UPDATE _arcreactor_utc_datetime_migration
        SET completed_at = UTC_TIMESTAMP(6) WHERE migration_key = v_migration_key;
        SELECT completed_at INTO v_completed_at
        FROM _arcreactor_utc_datetime_migration WHERE migration_key = v_migration_key;
    END IF;

    SET @arcreactor_utc_ddl = NULL;
    DROP TEMPORARY TABLE _arcreactor_utc_time_columns;
    SET SESSION time_zone = v_original_time_zone;
    SET SESSION group_concat_max_len = v_original_group_concat_max_len;
    DO RELEASE_LOCK(v_lock_name);
    SET v_locked = 0;
    SELECT v_migration_key AS migration, v_completed_at AS completed_at_utc,
           'Complete. Keep the marker; enable UTC clients before resuming writes.' AS status;
END$$
DELIMITER ;
CALL migrate_time_columns_to_utc_datetime(
    @utc_datetime_migration_confirmation,
    @hypervisor_maintenance_source_utc_offset,
    @instance_maintenance_source_utc_offset
);
DROP PROCEDURE migrate_time_columns_to_utc_datetime;
