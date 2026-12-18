-- Run once on an existing database before deploying the application update.
ALTER TABLE hypervisor_type
  ADD COLUMN made_in_china BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为中国制造' AFTER privately;

ALTER TABLE gpu_type
  ADD COLUMN made_in_china BOOLEAN NOT NULL DEFAULT FALSE COMMENT '是否为中国制造' AFTER description;
