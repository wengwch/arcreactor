-- Run once on the previous schema while the user-resources projection is stopped.
ALTER TABLE user_region_share
  DROP INDEX uk_user_system_share_region,
  DROP COLUMN system_region_id;
