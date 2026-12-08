-- The issuing service validates the allowed GPU type IDs.
-- This table is authoritative for voucher ownership and consumption, not an actor projection.
CREATE TABLE IF NOT EXISTS trial_voucher (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  description TEXT,
  gpu_type TEXT COMMENT 'Comma-separated GPU type IDs. NULL or empty allows all GPU types',
  hours INT NOT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  expires_at TIMESTAMP(6) NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'AVAILABLE',
  user_id VARCHAR(255) NOT NULL,
  locked_order_id VARCHAR(255),
  locked_gpu_type VARCHAR(255),
  locked_hours INT,
  locked_at TIMESTAMP(6) NULL,
  used_at TIMESTAMP(6) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_trial_voucher_order (locked_order_id),
  INDEX idx_trial_voucher_user (user_id, created_at, id),
  CONSTRAINT chk_trial_voucher_hours CHECK (hours > 0)
) ENGINE=InnoDB;
