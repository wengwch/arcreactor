-- Optional cleanup for existing databases after all application instances have been updated.
ALTER TABLE hypervisor_type
  DROP COLUMN vcpu_spec,
  DROP COLUMN gpu_spec;
