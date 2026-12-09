package com.griefcraft.sql;

import org.junit.Test;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.Assert.assertTrue;

/**
 * The LWC3 flags column can actually be dropped.
 * <p/>
 * Step 4.0.0_5 converts the old integer flags column into JSON and then drops
 * it. SQLite refuses to drop a column that an index still covers:
 *
 * <pre>
 * error in index in10 after drop column: no such column: flags
 * </pre>
 *
 * The index drops lived in {@code performMigrationSteps()} - after this step,
 * and only when {@code databaseVersion == 0}. An install whose version had
 * already moved on therefore kept its LWC3 index on {@code flags} forever: every
 * start failed 4.0.0_5, {@code load()} threw, and LWC disabled itself, with the
 * log pointing at "the line above" and no line above it. Real SQLite is used
 * here, so the ordering constraint is the engine's, not the test's.
 */
public class FlagsColumnDropTest {

    /**
     * The SQLite that shipped with LWC is 3.36+; the ALTER ... DROP COLUMN
     * support and the index check are both part of it.
     */
    private static Connection sqlite() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite::memory:");
    }

    @Test
    public void sqliteRefusesToDropAnIndexedColumn() throws Exception {
        Connection connection = sqlite();

        try {
            execute(connection, "CREATE TABLE lwc_protections (id INTEGER PRIMARY KEY, x INTEGER, y INTEGER, z INTEGER, flags INTEGER, data TEXT)");
            execute(connection, "CREATE INDEX in10 ON lwc_protections (flags)");

            boolean rejected;

            try {
                execute(connection, "ALTER TABLE lwc_protections DROP COLUMN flags");
                rejected = false;
            } catch (SQLException e) {
                rejected = true;
            }

            assertTrue("this SQLite accepts ALTER ... DROP COLUMN on an indexed column, so the "
                            + "ordering the migration now relies on is untested here",
                    rejected);
        } finally {
            connection.close();
        }
    }

    @Test
    public void theIndexDropsComeBeforeTheColumnDrop() throws Exception {
        Connection connection = sqlite();

        try {
            execute(connection, "CREATE TABLE lwc_protections (id INTEGER PRIMARY KEY, x INTEGER, y INTEGER, z INTEGER, flags INTEGER, data TEXT)");

            for (String index : new String[]{"in1", "in6", "in7", "in10"}) {
                execute(connection, "CREATE INDEX " + index + " ON lwc_protections (" + columnsOf(index) + ")");
            }

            // exactly what doUpdate400_5() now does, in that order
            for (String index : new String[]{"in1", "in6", "in7", "in10"}) {
                execute(connection, "DROP INDEX IF EXISTS " + index);
            }

            execute(connection, "ALTER TABLE lwc_protections DROP COLUMN flags");

            assertTrue("the flags column is still there after the drop", !hasColumn(connection, "flags"));
        } finally {
            connection.close();
        }
    }

    @Test
    public void theStepDropsTheIndexesBeforeTheColumn() throws Exception {
        // the source scan: the order inside doUpdate400_5() is the whole point,
        // and it is not visible from the SQL above
        File file = physDBSource();
        String source = read(file);

        int start = source.indexOf("private boolean doUpdate400_5() {");

        assertTrue("doUpdate400_5() was not found - the scan proves nothing", start >= 0);

        String body = source.substring(start, source.indexOf("\n    /**", start));

        int dropIndexAt = body.indexOf("dropIndex(\"protections\", \"in10\")");
        int dropColumnAt = body.indexOf("removeLegacyFlagsColumn()");

        assertTrue("doUpdate400_5() no longer drops the LWC3 indexes", dropIndexAt >= 0);
        assertTrue("doUpdate400_5() drops the flags column before the index that covers it, "
                        + "so SQLite rejects the ALTER on every start",
                dropColumnAt >= 0 && dropIndexAt < dropColumnAt);

        // the drop is in the helper since 4.5.97
        String helper = source.substring(source.indexOf("private boolean removeLegacyFlagsColumn() {"));
        helper = helper.substring(0, helper.indexOf("\n    /**"));

        assertTrue("the reason the column could not be dropped has to be logged: the "
                        + "step-rejected line points the admin at it",
                helper.contains("startup.schema.legacy.flags.failed"));

        assertTrue("an engine without ALTER ... DROP COLUMN has to be told apart from a "
                        + "real refusal, or the plugin never starts", helper.contains("isUnsupportedAlter("));
    }

    private static File physDBSource() {
        // surefire runs with the module as the working directory, an IDE may
        // not: look in the same three places the other source scans do
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "sql" + File.separator + "PhysDB.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("PhysDB.java was not found from " + new File("").getAbsolutePath()
                + " - the scan would prove nothing");
    }

    private static String read(File file) throws Exception {
        java.io.FileInputStream stream = new java.io.FileInputStream(file);

        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }

    private static String columnsOf(String index) {
        if (index.equals("in6")) {
            return "x, y, z";
        }

        if (index.equals("in7")) {
            return "y";
        }

        return index.equals("in10") ? "flags" : "x";
    }

    private static boolean hasColumn(Connection connection, String column) throws SQLException {
        Statement statement = connection.createStatement();

        try {
            statement.executeQuery("SELECT " + column + " FROM lwc_protections LIMIT 1");

            return true;
        } catch (SQLException e) {
            return false;
        } finally {
            statement.close();
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        Statement statement = connection.createStatement();

        try {
            statement.executeUpdate(sql);
        } finally {
            statement.close();
        }
    }
}
