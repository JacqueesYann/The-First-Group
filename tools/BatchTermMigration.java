import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.*;
import java.util.*;

/** Offline migration for the pre-semester schema. Keep the application stopped. */
public final class BatchTermMigration {
    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !(args[1].equals("report") || args[1].equals("apply"))) {
            throw new IllegalArgumentException("Usage: <jdbc-url> report|apply <mapping.tsv>");
        }
        try (Connection db = DriverManager.getConnection(args[0], System.getenv("XJT_DB_USER"),
                System.getenv("XJT_DB_PASSWORD"))) {
            migrate(db, args[1], args[2]);
        }
    }

    private static void migrate(Connection db, String mode, String path) throws Exception {
        boolean h2 = db.getMetaData().getDatabaseProductName().equals("H2");
        boolean hasTerm = hasColumn(db, "t_batch", "semester_id");
        Map<Long, String> pending = new LinkedHashMap<>();
        try (Statement stmt = db.createStatement(); ResultSet r = stmt.executeQuery(
                "SELECT id, course_id, class_name FROM t_batch"
                + (hasTerm ? " WHERE semester_id IS NULL" : "") + " ORDER BY id")) {
            while (r.next()) pending.put(r.getLong(1), r.getLong(2) + "\t"
                    + r.getString(3).replaceAll("[\\r\\n\\t]", " "));
        }
        if (mode.equals("report")) {
            List<String> rows = new ArrayList<>();
            rows.add("batch_id\tsemester_id\tcourse_id\tclass_name");
            pending.forEach((id, description) -> rows.add(id + "\t\t" + description));
            Files.write(Paths.get(path), rows, StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE_NEW);
            System.out.println("Pending batches: " + pending.size());
            return;
        }
        Map<Long, String> mappings = new LinkedHashMap<>();
        Set<String> terms = new HashSet<>();
        try (Statement stmt = db.createStatement(); ResultSet r = stmt.executeQuery("SELECT id FROM t_semester")) {
            while (r.next()) terms.add(r.getString(1));
        }
        for (String line : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8)) {
            if (line.startsWith("batch_id\t") || line.trim().isEmpty()) continue;
            String[] fields = line.split("\t", -1);
            if (fields.length < 2 || !terms.contains(fields[1])
                    || mappings.putIfAbsent(Long.valueOf(fields[0]), fields[1]) != null) {
                throw new IllegalArgumentException("Invalid or duplicate mapping: " + line);
            }
        }
        if (!mappings.keySet().containsAll(pending.keySet())) {
            throw new IllegalArgumentException("A valid semester mapping is required for every pending batch");
        }
        for (Long id : mappings.keySet()) {
            if (!pending.containsKey(id) && !alreadyMapped(db, id, mappings.get(id), hasTerm)) {
                throw new IllegalArgumentException("Unknown batch or conflicting confirmed mapping: " + id);
            }
        }
        if (count(db, "SELECT COUNT(*) FROM t_grade WHERE score < 0 OR score > 100") != 0
                || count(db, "SELECT COUNT(*) FROM t_grade g LEFT JOIN t_batch b ON b.id = g.batch_id WHERE b.id IS NULL") != 0
                || count(db, "SELECT COUNT(*) FROM t_batch b LEFT JOIN t_course c ON c.id = b.course_id WHERE c.id IS NULL") != 0) {
            throw new IllegalStateException("Invalid scores or orphan grade/course relations require review");
        }
        if (!hasColumn(db, "t_class", "archived_key")) {
            sql(db, "ALTER TABLE t_class ADD COLUMN archived_key BIGINT NOT NULL DEFAULT 0");
        }
        ensureEnrollmentSchema(db);
        if (!hasTerm) sql(db, "ALTER TABLE t_batch ADD COLUMN semester_id VARCHAR(16)");
        if (!hasColumn(db, "t_change", "course_owner")) {
            sql(db, "ALTER TABLE t_change ADD COLUMN course_owner VARCHAR(32)");
        }
        for (String field : Arrays.asList("from_value", "to_value")) {
            sql(db, "ALTER TABLE t_change " + (h2 ? "ALTER COLUMN " : "MODIFY COLUMN ")
                    + field + " VARCHAR(120)");
        }
        if (!hasIndex(db, "t_class", "uk_class_active_name"))
            sql(db, "CREATE UNIQUE INDEX uk_class_active_name ON t_class (name, archived_key)");
        if (hasIndex(db, "t_class", "uk_class_name")) dropIndex(db, h2, "t_class", "uk_class_name");

        db.setAutoCommit(false);
        try (PreparedStatement update = db.prepareStatement("UPDATE t_batch SET semester_id=? WHERE id=? AND semester_id IS NULL")) {
            for (Long id : pending.keySet()) {
                update.setString(1, mappings.get(id));
                update.setLong(2, id);
                update.addBatch();
            }
            update.executeBatch();
            sql(db, "INSERT INTO t_class (id,name,tone,archived_key) "
                    + "SELECT -b.id,b.class_name,'sky',-b.id FROM t_batch b WHERE b.class_id IS NULL");
            sql(db, "UPDATE t_batch SET class_id = -id WHERE class_id IS NULL");
            db.commit();
        } catch (Exception failure) {
            db.rollback();
            throw failure;
        } finally {
            db.setAutoCommit(true);
        }
        if (!hasIndex(db, "t_batch", "uk_batch_course_class_term"))
            sql(db, "CREATE UNIQUE INDEX uk_batch_course_class_term ON t_batch (course_id,class_id,semester_id)");
        if (hasIndex(db, "t_batch", "uk_batch_course_class")) dropIndex(db, h2, "t_batch", "uk_batch_course_class");
        sql(db, h2 ? "ALTER TABLE t_batch ALTER COLUMN class_id SET NOT NULL"
                : "ALTER TABLE t_batch MODIFY COLUMN class_id BIGINT NOT NULL");
        sql(db, h2 ? "ALTER TABLE t_batch ALTER COLUMN semester_id SET NOT NULL"
                : "ALTER TABLE t_batch MODIFY COLUMN semester_id VARCHAR(16) NOT NULL");
        System.out.println("Mapped batches: " + pending.size());
    }

    private static void ensureEnrollmentSchema(Connection db) throws SQLException {
        addColumn(db, "t_student", "enroll_year", "VARCHAR(4)");
        addColumn(db, "t_student", "major", "VARCHAR(50)");
        addColumn(db, "t_student", "status", "VARCHAR(16) NOT NULL DEFAULT 'enrolled'");
        addColumn(db, "t_student", "status_updated_at", "VARCHAR(30)");
        sql(db, "CREATE TABLE IF NOT EXISTS t_status_change ("
                + "id BIGINT NOT NULL PRIMARY KEY, student_no VARCHAR(20) NOT NULL, "
                + "student_name VARCHAR(50) NOT NULL, change_type VARCHAR(16) NOT NULL, "
                + "from_value VARCHAR(50), to_value VARCHAR(50), reason VARCHAR(240), "
                + "operator VARCHAR(50), created_at VARCHAR(30) NOT NULL)");
        if (!hasIndex(db, "t_status_change", "idx_status_change_student")) {
            sql(db, "CREATE INDEX idx_status_change_student ON t_status_change (student_no, created_at)");
        }
        if (!hasIndex(db, "t_status_change", "idx_status_change_time")) {
            sql(db, "CREATE INDEX idx_status_change_time ON t_status_change (created_at)");
        }
    }

    private static void addColumn(Connection db, String table, String column, String type) throws SQLException {
        if (!hasColumn(db, table, column)) {
            sql(db, "ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
        }
    }

    private static boolean alreadyMapped(Connection db, long id, String term, boolean hasTerm) throws SQLException {
        if (!hasTerm) return false;
        try (PreparedStatement stmt = db.prepareStatement("SELECT semester_id FROM t_batch WHERE id=?")) {
            stmt.setLong(1, id);
            try (ResultSet r = stmt.executeQuery()) { return r.next() && term.equals(r.getString(1)); }
        }
    }

    private static String tableName(Connection db, String table) throws SQLException {
        return db.getMetaData().storesUpperCaseIdentifiers() ? table.toUpperCase(Locale.ROOT) : table;
    }

    private static boolean hasColumn(Connection db, String table, String column) throws SQLException {
        try (ResultSet r = db.getMetaData().getColumns(db.getCatalog(), db.getSchema(), tableName(db, table), null)) {
            while (r.next()) if (column.equalsIgnoreCase(r.getString("COLUMN_NAME"))) return true;
            return false;
        }
    }

    private static boolean hasIndex(Connection db, String table, String index) throws SQLException {
        try (ResultSet r = db.getMetaData().getIndexInfo(db.getCatalog(), db.getSchema(), tableName(db, table), false, false)) {
            while (r.next()) if (index.equalsIgnoreCase(r.getString("INDEX_NAME"))) return true;
            return false;
        }
    }

    private static long count(Connection db, String query) throws SQLException {
        try (Statement stmt = db.createStatement(); ResultSet r = stmt.executeQuery(query)) { r.next(); return r.getLong(1); }
    }

    private static void sql(Connection db, String sql) throws SQLException {
        try (Statement stmt = db.createStatement()) { stmt.executeUpdate(sql); }
    }

    private static void dropIndex(Connection db, boolean h2, String table, String index) throws SQLException {
        sql(db, "DROP INDEX " + index + (h2 ? "" : " ON " + table));
    }
}
