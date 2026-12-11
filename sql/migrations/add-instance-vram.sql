-- Run once on an existing instance_view table before deploying the application update.
ALTER TABLE instance_view
  ADD COLUMN vram INT NOT NULL DEFAULT 0 COMMENT 'Total GPU memory in GB' AFTER gpu_count;
