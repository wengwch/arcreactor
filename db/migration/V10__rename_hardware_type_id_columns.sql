ALTER TABLE hypervisor_host
  RENAME COLUMN hypervisor_type TO hypervisor_type_id,
  RENAME COLUMN cpu_type TO cpu_type_id,
  RENAME COLUMN ram_type TO ram_type_id,
  RENAME COLUMN disk_type TO disk_type_id,
  RENAME COLUMN gpu_type TO gpu_type_id;

ALTER TABLE flavor
  RENAME COLUMN hypervisor_type TO hypervisor_type_id;

ALTER TABLE image_category
  RENAME COLUMN hypervisor_types TO hypervisor_type_ids;

ALTER TABLE instance_view
  RENAME COLUMN hypervisor_type TO hypervisor_type_id;
