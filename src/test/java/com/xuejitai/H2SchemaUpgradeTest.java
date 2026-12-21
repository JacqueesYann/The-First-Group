package com.xuejitai;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

class H2SchemaUpgradeTest {
    @Test
    void upgradesLegacyTablesAndCanRestart() throws Exception {
        try (Connection db = DriverManager.getConnection("jdbc:h2:mem:upgrade;MODE=MySQL;DATABASE_TO_LOWER=TRUE");
             Statement sql = db.createStatement()) {
            sql.execute("CREATE TABLE t_class(id BIGINT PRIMARY KEY, name VARCHAR(50), tone VARCHAR(16))");
            sql.execute("CREATE UNIQUE INDEX uk_class_name ON t_class(name)");
            sql.execute("INSERT INTO t_class VALUES(1, 'A', 'blue')");
            sql.execute("CREATE TABLE t_semester(id VARCHAR(16) PRIMARY KEY, is_current INT)");
            sql.execute("INSERT INTO t_semester VALUES('2025-2', 1)");
            sql.execute("CREATE TABLE t_batch(id BIGINT PRIMARY KEY, course_id BIGINT, class_id BIGINT)");
            sql.execute("CREATE UNIQUE INDEX uk_batch_course_class ON t_batch(course_id, class_id)");
            sql.execute("INSERT INTO t_batch VALUES(1, 10, 1)");
            sql.execute("CREATE TABLE t_change(id BIGINT PRIMARY KEY, course_code VARCHAR(16))");
            sql.execute("INSERT INTO t_change VALUES(1, 'CS')");

            ResourceDatabasePopulator schema = new ResourceDatabasePopulator(new ClassPathResource("schema-h2.sql"));
            schema.setSqlScriptEncoding("UTF-8");
            schema.populate(db);
            assertEquals(1, sql.executeUpdate("UPDATE t_class SET archived_key=id WHERE archived_key=0"));
            sql.execute("INSERT INTO t_class(id, name) VALUES(2, 'A')");
            sql.execute("INSERT INTO t_batch(id, course_id, class_id, semester_id) VALUES(2, 10, 1, '2026-1')");
            schema.populate(db);
            try (ResultSet rows = sql.executeQuery("SELECT semester_id, course_owner FROM t_batch JOIN t_change USING(id)")) {
                assertTrue(rows.next());
                assertEquals("2025-2", rows.getString(1));
                assertNull(rows.getString(2));
            }
        }
    }
}
