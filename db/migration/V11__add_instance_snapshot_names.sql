ALTER TABLE instance_view
  ADD COLUMN region_name VARCHAR(255) NULL COMMENT '区域名称快照' AFTER region_id,
  ADD COLUMN hypervisor_type_name VARCHAR(255) NULL COMMENT '机型名称快照' AFTER hypervisor_type_id,
  ADD COLUMN flavor_name VARCHAR(255) NULL COMMENT '规格名称快照' AFTER flavor_id,
  ADD COLUMN ram_type_name VARCHAR(255) NULL COMMENT '内存类型名称快照' AFTER memory_gb,
  ADD COLUMN disk_type_name VARCHAR(255) NULL COMMENT '磁盘类型名称快照' AFTER disk_gb;
