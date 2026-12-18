CREATE TABLE IF NOT EXISTS cpu_type (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS disk_type (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS gpu_driver (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  vendor_name VARCHAR(255),
  version VARCHAR(255) NOT NULL,
  description TEXT,
  PRIMARY KEY (id),
  UNIQUE KEY uk_gpu_driver_name_version (name, version)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS gpu_type (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  vendor_name VARCHAR(255),
  vendor_code VARCHAR(255),
  product_name VARCHAR(255),
  product_code VARCHAR(255),
  description TEXT,
  made_in_china BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为中国制造',
  vram BIGINT NOT NULL DEFAULT 0 COMMENT 'GB',
  pci_passthrough_alias VARCHAR(255),
  gpu_driver_id VARCHAR(255),
  PRIMARY KEY (id),
  CONSTRAINT fk_gpu_type_gpu_driver FOREIGN KEY (gpu_driver_id) REFERENCES gpu_driver (id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ram_type (
  id VARCHAR(255) NOT NULL,
  name VARCHAR(255) NOT NULL,
  PRIMARY KEY (id)
) ENGINE=InnoDB;
