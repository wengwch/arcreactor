-- Run once on an existing instance_view table before deploying the application update.
ALTER TABLE instance_view
  ADD COLUMN expected_maintenance_time DATETIME(6) NULL AFTER hypervisor_id;
