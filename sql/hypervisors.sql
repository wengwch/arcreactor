CREATE TABLE IF NOT EXISTS hypervisor_type (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  description TEXT,
  order_idx INT NOT NULL DEFAULT 0,
  region_id VARCHAR(255),
  cpu_type_id VARCHAR(255),
  ram_type_id VARCHAR(255),
  disk_type_id VARCHAR(255),
  gpu_type_id VARCHAR(255),
  vcpu_unit INT NOT NULL DEFAULT 0,
  ram_unit INT NOT NULL DEFAULT 0 COMMENT 'GB',
  disk_unit INT NOT NULL DEFAULT 0,
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  privately BOOLEAN NOT NULL DEFAULT FALSE,
  made_in_china BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为中国制造',
  original_hourly_pay_price DECIMAL(19,6),
  original_daily_pay_price DECIMAL(19,6),
  original_weekly_pay_price DECIMAL(19,6),
  original_monthly_pay_price DECIMAL(19,6),
  discount_hourly_pay_price DECIMAL(19,6),
  discount_daily_pay_price DECIMAL(19,6),
  discount_weekly_pay_price DECIMAL(19,6),
  discount_monthly_pay_price DECIMAL(19,6),
  PRIMARY KEY (id)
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

CREATE TABLE IF NOT EXISTS hypervisor_host (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  description TEXT,
  hostname VARCHAR(255),
  ip VARCHAR(255),
  os_hypervisor_id VARCHAR(255),
  hypervisor_type VARCHAR(255),
  cpu_type VARCHAR(255),
  ram_type VARCHAR(255),
  disk_type VARCHAR(255),
  gpu_type VARCHAR(255),
  -- Maintenance sync/configuration stages totals and usage; UpdateCapacity accepts them before enabling.
  vcpus INT NOT NULL DEFAULT 0,
  ram BIGINT NOT NULL DEFAULT 0 COMMENT 'GB',
  disk BIGINT NOT NULL DEFAULT 0 COMMENT 'GB',
  gpus INT NOT NULL DEFAULT 0,
  -- Usage includes the synchronized baseline and subsequent confirmed allocations.
  used_vcpus INT NOT NULL DEFAULT 0,
  used_ram BIGINT NOT NULL DEFAULT 0 COMMENT 'GB',
  used_disk BIGINT NOT NULL DEFAULT 0 COMMENT 'GB',
  used_gpus INT NOT NULL DEFAULT 0,
  running_vms INT NOT NULL DEFAULT 0,
  status VARCHAR(255),
  state VARCHAR(255),
  hypervisor_status VARCHAR(32) NOT NULL DEFAULT 'MAINTENANCE',
  expected_maintenance_time DATETIME(6),
  enabled BOOLEAN NOT NULL DEFAULT TRUE,
  region_id VARCHAR(255) NOT NULL,
  reserved_vcpu INT NOT NULL DEFAULT 0,
  available_vcpu INT GENERATED ALWAYS AS (vcpus - used_vcpus - reserved_vcpu) STORED,
  reserved_memory_gb BIGINT NOT NULL DEFAULT 0 COMMENT 'GB',
  available_memory_gb BIGINT GENERATED ALWAYS AS
    (ram - used_ram - reserved_memory_gb) STORED,
  reserved_disk_gb BIGINT NOT NULL DEFAULT 0 COMMENT 'GB',
  available_disk_gb BIGINT GENERATED ALWAYS AS
    (disk - used_disk - reserved_disk_gb) STORED,
  reserved_gpu INT NOT NULL DEFAULT 0,
  available_gpu INT GENERATED ALWAYS AS (gpus - used_gpus - reserved_gpu) STORED,
  projection_version BIGINT NOT NULL DEFAULT 0,
  updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  UNIQUE KEY uk_hypervisor_host_region_os_id (region_id, os_hypervisor_id),
  INDEX idx_hypervisor_host_candidate (
    hypervisor_status, region_id, hypervisor_type,
    available_vcpu, available_memory_gb, available_disk_gb, available_gpu)
) ENGINE=InnoDB;
