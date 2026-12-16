-- Select the target database first. Back up before applying DDL.
-- Only add a missing column. Never recreate the grades table.
SET @remark_ddl = IF(
    EXISTS(SELECT 1 FROM information_schema.columns
           WHERE table_schema = DATABASE() AND table_name = 't_grade' AND column_name = 'remark'),
    'SELECT 1', 'ALTER TABLE t_grade ADD COLUMN remark VARCHAR(200) NULL');
PREPARE upgrade_remark FROM @remark_ddl;
EXECUTE upgrade_remark;
DEALLOCATE PREPARE upgrade_remark;
