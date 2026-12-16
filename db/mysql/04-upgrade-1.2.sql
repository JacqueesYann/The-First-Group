-- Upgrade 1.1.x in place after 03-grade-remark.sql. Select the target DB first.
-- No automatic teacher grant. Review owners and course credits after migration.

SET @upgrade = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='t_user' AND column_name='failed_attempts'),
    'SELECT 1', 'ALTER TABLE t_user ADD COLUMN failed_attempts INT NOT NULL DEFAULT 0');
PREPARE upgrade_column FROM @upgrade;
EXECUTE upgrade_column;
DEALLOCATE PREPARE upgrade_column;

SET @upgrade = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='t_user' AND column_name='locked_until'),
    'SELECT 1', 'ALTER TABLE t_user ADD COLUMN locked_until VARCHAR(30) NULL');
PREPARE upgrade_column FROM @upgrade;
EXECUTE upgrade_column;
DEALLOCATE PREPARE upgrade_column;

SET @upgrade = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='t_class' AND column_name='owner_no'),
    'SELECT 1', 'ALTER TABLE t_class ADD COLUMN owner_no VARCHAR(32) NOT NULL DEFAULT ''''');
PREPARE upgrade_column FROM @upgrade;
EXECUTE upgrade_column;
DEALLOCATE PREPARE upgrade_column;

SET @upgrade = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='t_student' AND column_name='owner_no'),
    'SELECT 1', 'ALTER TABLE t_student ADD COLUMN owner_no VARCHAR(32) NOT NULL DEFAULT ''''');
PREPARE upgrade_column FROM @upgrade;
EXECUTE upgrade_column;
DEALLOCATE PREPARE upgrade_column;

SET @upgrade = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='t_course' AND column_name='credits'),
    'SELECT 1', 'ALTER TABLE t_course ADD COLUMN credits INT NOT NULL DEFAULT 2');
PREPARE upgrade_column FROM @upgrade;
EXECUTE upgrade_column;
DEALLOCATE PREPARE upgrade_column;
