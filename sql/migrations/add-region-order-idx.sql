-- Run once on an existing region table before deploying the application update.
ALTER TABLE region
  ADD COLUMN order_idx INT NOT NULL DEFAULT 0 AFTER description;
