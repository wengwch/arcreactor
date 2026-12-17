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
