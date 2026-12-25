ALTER TABLE instance_view
  ADD COLUMN initial_parent_max_mbps INT NULL COMMENT '创建时父端口速率上限，单位 Mbit/s，0 表示不限速' AFTER os_parent_qos_egress_rule_id,
  ADD COLUMN initial_parent_max_burst_mbits INT NULL COMMENT '创建时父端口突发额度，单位 Mbit' AFTER initial_parent_max_mbps,
  ADD COLUMN initial_sub_max_mbps INT NULL COMMENT '创建时子端口速率上限，单位 Mbit/s，0 表示不限速' AFTER os_sub_qos_egress_rule_id,
  ADD COLUMN initial_sub_max_burst_mbits INT NULL COMMENT '创建时子端口突发额度，单位 Mbit' AFTER initial_sub_max_mbps;
