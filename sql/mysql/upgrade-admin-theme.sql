-- 在 system_users 基线后执行；只加列，不改写原有用户。NULL 表示使用默认主题。
SET @theme_ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'system_users' AND column_name = 'theme_preference'
), 'SELECT 1', 'ALTER TABLE system_users ADD COLUMN theme_preference VARCHAR(255) NULL COMMENT ''管理端个人主题''');
PREPARE admin_theme_stmt FROM @theme_ddl;
EXECUTE admin_theme_stmt;
DEALLOCATE PREPARE admin_theme_stmt;
