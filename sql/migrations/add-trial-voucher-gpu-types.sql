-- Run once on the single-type schema while voucher writes are paused.
-- GPU type IDs in the comma-separated format must not contain commas.
ALTER TABLE trial_voucher
  ADD COLUMN gpu_type_csv TEXT AFTER description,
  ADD COLUMN locked_gpu_type VARCHAR(255) AFTER locked_order_id;

UPDATE trial_voucher
SET gpu_type_csv = gpu_type,
    locked_gpu_type = CASE WHEN locked_order_id IS NOT NULL THEN gpu_type END;

-- Dropping the old column also removes its implicit foreign-key index.
ALTER TABLE trial_voucher
  DROP FOREIGN KEY fk_trial_voucher_gpu_type,
  DROP COLUMN gpu_type;

ALTER TABLE trial_voucher
  CHANGE COLUMN gpu_type_csv gpu_type TEXT COMMENT 'Comma-separated GPU type IDs. NULL or empty allows all GPU types';
