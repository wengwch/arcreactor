-- Run once on the existing schema before starting the updated application.
ALTER TABLE flavor
  RENAME COLUMN cpu_type TO cpu_type_id,
  RENAME COLUMN ram_type TO ram_type_id,
  RENAME COLUMN disk_type TO disk_type_id,
  RENAME COLUMN gpu_type TO gpu_type_id;
