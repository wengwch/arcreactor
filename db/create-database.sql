-- 在 Flyway 首次迁移前手动执行。已有同名库时保留其配置和数据。
CREATE DATABASE IF NOT EXISTS `arc_reactor`
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_zh_0900_as_cs;

-- 显示实际配置，便于核对已有库的默认值。
SELECT SCHEMA_NAME, DEFAULT_CHARACTER_SET_NAME, DEFAULT_COLLATION_NAME
FROM information_schema.SCHEMATA
WHERE SCHEMA_NAME = 'arc_reactor';
