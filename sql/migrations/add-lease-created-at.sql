-- Run once on existing lease views before deploying the new projection.
ALTER TABLE lease_view ADD COLUMN created_at TIMESTAMP(6) NULL AFTER workflow_version;

-- LeaseCreated is the first event. Its envelope timestamp has millisecond precision.
UPDATE lease_view AS lease
JOIN pekko_event_journal AS journal
  ON journal.persistence_id = CONCAT('lease|', lease.lease_id)
  AND journal.entity_type = 'lease' AND journal.seq_nr = 1 AND journal.deleted = FALSE
SET lease.created_at = TIMESTAMPADD(MICROSECOND, -MOD(MICROSECOND(journal.db_timestamp), 1000), journal.db_timestamp)
WHERE lease.created_at IS NULL;

-- At version 1 the creation event is still the only update to the projection.
UPDATE lease_view SET created_at = updated_at
WHERE created_at IS NULL AND workflow_version = 1;
