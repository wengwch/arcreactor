-- Run once with all old application nodes stopped, before starting the new version.
-- If lease_view lacks created_at, run add-lease-created-at.sql before renaming workflow_version.
-- Renaming preserves the projected sequence numbers and the defaults on registration rows.
ALTER TABLE hypervisor_host RENAME COLUMN resource_version TO projection_version;
ALTER TABLE floating_ip RENAME COLUMN resource_version TO projection_version;
ALTER TABLE port_forwarding RENAME COLUMN resource_version TO projection_version;
ALTER TABLE user_cluster_project RENAME COLUMN resource_version TO projection_version;
ALTER TABLE user_region_share RENAME COLUMN resource_version TO projection_version;
ALTER TABLE user_region_network RENAME COLUMN resource_version TO projection_version;
ALTER TABLE user_region_router RENAME COLUMN resource_version TO projection_version;

ALTER TABLE instance_view RENAME COLUMN workflow_version TO projection_version;
ALTER TABLE lease_view RENAME COLUMN workflow_version TO projection_version;
ALTER TABLE order_view RENAME COLUMN workflow_version TO projection_version;
