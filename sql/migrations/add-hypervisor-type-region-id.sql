-- Run once on an existing database before deploying the application update.
ALTER TABLE hypervisor_type
  ADD COLUMN region_id VARCHAR(255) NULL AFTER order_idx;
