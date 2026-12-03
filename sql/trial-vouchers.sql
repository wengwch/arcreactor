-- Apply after sql/hardware-types.sql, before using trial vouchers.
-- This table is authoritative for voucher ownership and consumption, not an actor projection.
CREATE TABLE IF NOT EXISTS trial_voucher (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  description TEXT,
  gpu_type VARCHAR(255) NOT NULL,
  hours INT NOT NULL,
  created_at TIMESTAMP(6) NOT NULL,
  expires_at TIMESTAMP(6) NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'AVAILABLE',
  user_id VARCHAR(255) NOT NULL,
  locked_order_id VARCHAR(255),
  locked_hours INT,
  locked_at TIMESTAMP(6) NULL,
  used_at TIMESTAMP(6) NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_trial_voucher_order (locked_order_id),
  INDEX idx_trial_voucher_user (user_id, created_at, id),
  CONSTRAINT fk_trial_voucher_gpu_type FOREIGN KEY (gpu_type) REFERENCES gpu_type (id),
  CONSTRAINT chk_trial_voucher_hours CHECK (hours > 0),
  CONSTRAINT chk_trial_voucher_locked_hours CHECK (locked_hours IS NULL OR (locked_hours > 0 AND locked_hours <= hours))
) ENGINE=InnoDB;
