-- One-time MySQL 8 upgrade from the trial_voucher schema (c650250).
-- Skip on fresh installations. Stop all writers and back up the database before running.
-- DDL commits implicitly. Stop on the first error and do not rerun completed ALTER statements.
--
-- The instance_view change removes description permanently and preserves existing remarks.
-- It expects both columns to exist. Retire old readers and writers before dropping description.
--
-- This is a schema-only cutover for a fresh rental dataset. The old trial_voucher table
-- and obsolete trial and amount columns on the projections will be permanently deleted.
-- Start with empty lease_view and order_view tables. Use fresh lease/order journals,
-- snapshots and projection offsets for the new application. This script does not reset Pekko.

-- Authoritative business data. Never truncate these tables when rebuilding actor projections.
CREATE TABLE IF NOT EXISTS coupon (
  id VARCHAR(255) NOT NULL,
  user_id VARCHAR(255) NOT NULL,
  type VARCHAR(32) NOT NULL,
  name VARCHAR(255) NOT NULL,
  description TEXT,
  rule_version INT NOT NULL,
  benefit JSON NOT NULL,
  conditions JSON NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'AVAILABLE',
  valid_from DATETIME(6) NOT NULL,
  expires_at DATETIME(6) NOT NULL,
  locked_order_id VARCHAR(255),
  locked_at DATETIME(6) NULL,
  used_at DATETIME(6) NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  INDEX idx_coupon_order (locked_order_id),
  INDEX idx_coupon_user_available (user_id, status, expires_at),
  INDEX idx_coupon_user_created (user_id, created_at DESC),
  INDEX idx_coupon_expiry (status, expires_at),
  CONSTRAINT chk_coupon_validity CHECK (valid_from < expires_at)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS order_reservation (
  order_id VARCHAR(255) NOT NULL,
  user_id VARCHAR(255) NOT NULL,
  lease_id VARCHAR(255) NOT NULL,
  pricing_context JSON NOT NULL,
  payment_snapshot JSON NULL,
  amount DECIMAL(19,2) NULL,
  locked_at DATETIME(6) NULL,
  deduct_amount DECIMAL(19,2) NULL,
  settled_at DATETIME(6) NULL,
  lock_error VARCHAR(128),
  settle_error VARCHAR(128),
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (order_id),
  INDEX idx_reservation_lease (lease_id),
  CONSTRAINT chk_reservation_amount CHECK (amount IS NULL OR amount >= 0),
  CONSTRAINT chk_reservation_deduction CHECK (deduct_amount IS NULL OR
    (locked_at IS NOT NULL AND deduct_amount BETWEEN 0 AND amount))
) ENGINE=InnoDB;

-- A NULL type applies to all types. Each rate is the fraction of the original price to pay.
CREATE TABLE IF NOT EXISTS rental_price_rule (
  id VARCHAR(255) NOT NULL,
  hypervisor_type_id VARCHAR(255),
  name VARCHAR(255) NOT NULL,
  description TEXT,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  start_minute SMALLINT UNSIGNED NOT NULL,
  end_minute SMALLINT UNSIGNED NOT NULL,
  hourly_discount_rate DECIMAL(7,6) NOT NULL DEFAULT 1,
  daily_discount_rate DECIMAL(7,6) NOT NULL DEFAULT 1,
  weekly_discount_rate DECIMAL(7,6) NOT NULL DEFAULT 1,
  monthly_discount_rate DECIMAL(7,6) NOT NULL DEFAULT 1,
  valid_from DATETIME(6) NOT NULL,
  valid_until DATETIME(6) NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  INDEX idx_price_rule_match (hypervisor_type_id, enabled, valid_from, valid_until),
  CONSTRAINT chk_price_rule_window CHECK (
    start_minute < 1440 AND end_minute BETWEEN 1 AND 1440 AND start_minute <> end_minute
  ),
  CONSTRAINT chk_price_rule_rates CHECK (
    hourly_discount_rate > 0 AND hourly_discount_rate <= 1
    AND daily_discount_rate > 0 AND daily_discount_rate <= 1
    AND weekly_discount_rate > 0 AND weekly_discount_rate <= 1
    AND monthly_discount_rate > 0 AND monthly_discount_rate <= 1
  ),
  CONSTRAINT chk_price_rule_validity CHECK (valid_until IS NULL OR valid_from < valid_until)
) ENGINE=InnoDB;

ALTER TABLE lease_view
  DROP COLUMN trial_voucher_id,
  DROP COLUMN gpu_type,
  DROP COLUMN trial_hours,
  DROP COLUMN trial_order_id,
  DROP COLUMN current_amount,
  DROP COLUMN pending_amount,
  DROP COLUMN settlement_amount,
  DROP COLUMN settlement_deduct_amount;

ALTER TABLE order_view
  DROP COLUMN trial_voucher_id,
  DROP COLUMN gpu_type,
  DROP COLUMN trial_hours,
  ADD COLUMN coupon_ids TEXT NOT NULL AFTER lease_id,
  MODIFY COLUMN amount DECIMAL(19,2) NULL;

-- Apply this change only if instance_view still has its description column.
ALTER TABLE instance_view
  DROP COLUMN description,
  MODIFY COLUMN remark TEXT;

-- No voucher balances or lock records are copied to coupon or order_reservation.
DROP TABLE IF EXISTS trial_voucher;
