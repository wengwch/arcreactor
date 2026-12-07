-- Run once on existing databases after all application instances have been updated.
ALTER TABLE hypervisor_type DROP COLUMN gpu_total;
