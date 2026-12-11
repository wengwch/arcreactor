-- Run once on existing lease views before deploying the new projection.
ALTER TABLE lease_view ADD COLUMN created_at TIMESTAMP(6) NULL AFTER workflow_version;
