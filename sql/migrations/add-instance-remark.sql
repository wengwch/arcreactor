-- Run once on an existing instance_view table before deploying the application update.
ALTER TABLE instance_view
  ADD COLUMN remark VARCHAR(255) DEFAULT NULL AFTER description;
