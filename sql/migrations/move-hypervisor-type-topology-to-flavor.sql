-- Run once on the previous schema after stopping old application instances
-- and before starting the updated application.
ALTER TABLE flavor
  ADD COLUMN numa_node_cnt INT NOT NULL DEFAULT 2 AFTER vram,
  ADD COLUMN socket_cnt INT NOT NULL DEFAULT 2 AFTER numa_node_cnt;

-- Flavors without a matching hypervisor type keep the defaults.
UPDATE flavor f
JOIN hypervisor_type ht ON ht.id = f.hypervisor_type
SET f.numa_node_cnt = ht.numa_node_cnt,
    f.socket_cnt = ht.socket_cnt;

ALTER TABLE hypervisor_type
  DROP COLUMN numa_node_cnt,
  DROP COLUMN socket_cnt;
