package com.griefcraft.sql;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.sql.Connection;
import java.sql.DriverManager;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The three startup lines a SQLite install printed about its own database, and
 * what was wrong with them.
 * <p/>
 * A 4.6.27 startup log on a working SQLite install said:
 *
 * <pre>
 * Connecting to SQLite (local file: ...lwc.db)
 * SQLite engine unknown (driver unknown, loaded from .../sqlite-jdbc-3.7.2.jar)
 * ...
 * Schema brought up to date (version 7): 7 steps applied
 * </pre>
 *
 * <ul>
 * <li>{@code describeSQLiteEngine()} asks the database for
 * {@code SELECT sqlite_version()}, and it was called <b>before</b>
 * {@link Database#connect()}. There was no connection, so the probe had nothing
 * to ask, and the line could only ever answer "unknown" - for the engine and,
 * because the whole method is one statement list, for the driver too. It is the
 * one line whose purpose is to say whether the server substituted an old driver,
 * and it never said anything;</li>
 * <li>the same line then printed the jar the driver came from, which on that
 * server was {@code sqlite-jdbc-3.7.2} - the evidence that was being looked for,
 * printed next to two "unknown"s and read as "the probe does not work";</li>
 * <li>the step count was {@code databaseVersion}, i.e. the version the schema
 * ended at, not how many steps ran. On a fresh install both are 7, so the line
 * "7 steps applied" was right by accident; on a database that needed one step
 * the same message said "3 steps applied". It is now the difference.</li>
 * </ul>
 */
public class StartupDiagnosticsTest {

    @Test
    public void theEngineIsDescribedOnlyWithAConnection() throws Exception {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");

        try {
            Database database = new PhysDB(Database.Type.SQLite);
            database.setConnection(connection);

            String line = database.describeSQLiteEngine();

            assertNotNull("describeSQLiteEngine() answered null", line);
            assertFalse("the engine is still reported as unknown although the connection is open: " + line,
                    line.toLowerCase(java.util.Locale.ROOT).contains("unknown"));
            assertTrue("the SQLite version is not in the line at all: " + line,
                    line.matches(".*\\d+\\.\\d+.*"));
        } finally {
            connection.close();
        }
    }

    @Test
    public void theProbeDoesNotThrowWithoutAConnection() {
        Database database = new PhysDB(Database.Type.SQLite);

        // this is the state the line used to be printed in. It has to answer,
        // not throw: the version is unknown, and that is a legitimate answer
        String line = database.describeSQLiteEngine();

        assertNotNull("describeSQLiteEngine() threw or answered null without a connection", line);
        assertTrue("the line no longer mentions SQLite at all: " + line,
                line.toLowerCase(java.util.Locale.ROOT).contains("sqlite"));
    }

    @Test
    public void theDriverVersionComesFromTheJarName() {
        assertEquals("the version in the server's own driver path was not read", "3.7.2",
                Database.versionFromJarPath(
                        "/home/server/libraries/org/xerial/sqlite-jdbc/3.7.2/sqlite-jdbc-3.7.2.jar"));

        // the shape a code source takes when the driver is a nested entry: the
        // 1.7.10 server reports .../sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class
        assertEquals("the entry part of the code source was read as the jar name", "3.7.2",
                Database.versionFromJarPath(
                        "file:/C:/Users/x/Desktop/TEST/libraries/org/xerial/sqlite-jdbc/3.7.2/"
                                + "sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class"));

        // the shape a Russian-Windows install reports after the escapes are
        // decoded: the cyrillic directory, forward slashes and the "file:/"
        // prefix the raw code source carries
        assertEquals("the decoded Windows jar path was not read", "3.7.2",
                Database.versionFromJarPath(
                        "file:/C:/Users/Администратор/Desktop/TEST/libraries/org/xerial/sqlite-jdbc/3.7.2/sqlite-jdbc-3.7.2.jar"));

        // the entry form on the same decoded path: the entry part is cut off
        // before the version scan, so it cannot be read as the jar name
        assertEquals("the entry part of a decoded path was read as the jar name", "3.7.2",
                Database.versionFromJarPath(
                        "file:/C:/Users/Администратор/Desktop/TEST/libraries/org/xerial/sqlite-jdbc/3.7.2/sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class"));

        // the plugin's own name must not be read as a driver version
        assertEquals("the plugin jar name was read as a version", null,
                Database.versionFromJarPath("file:/opt/mc/plugins/LWC-v4.6.28.jar"));

        // a name with no version in it is not guessed at
        assertEquals("a jar name without a version answered something", null,
                Database.versionFromJarPath("/plugins/LWC.jar"));
        assertEquals("a null path answered something", null, Database.versionFromJarPath(null));
    }

    @Test
    public void theEngineIsPrintedAfterConnect() throws Exception {
        String source = read("core/src/main/java/com/griefcraft/lwc/LWC.java");
        String body = methodBody(source, "public void load()");

        assertTrue("LWC.load() was not found - the scan proves nothing", body != null);

        int connect = body.indexOf("physicalDatabase.connect()");
        int describe = body.indexOf("describeSQLiteEngine()");

        assertTrue("the SQLite engine is no longer described at startup", describe >= 0);
        assertTrue("the engine is described before the connection exists, so the line can only report "
                        + "\"unknown\" - the probe asks the database itself",
                connect >= 0 && connect < describe);
    }

    @Test
    public void theMigratedLineCountsStepsAndNotTheVersion() throws Exception {
        String source = read("core/src/main/java/com/griefcraft/sql/PhysDB.java");
        String body = methodBody(source, "public void performDatabaseUpdates()");

        assertTrue("performDatabaseUpdates() was not found - the scan proves nothing", body != null);

        assertTrue("the step count passed to the message is the schema version again, so the line says "
                        + "\"N steps applied\" where N is the version it ended at:\n" + body,
                body.contains("databaseVersion - startingVersion"));

        assertFalse("the message still receives databaseVersion as its step count:\n" + body,
                body.contains("message(\"startup.schema.migrated\", databaseVersion"));
    }

    @Test
    public void aServerIsNotDescribedAsALocalFile() throws Exception {
        String en = read("core/src/main/resources/lang/console_en.properties");
        String ru = read("core/src/main/resources/lang/console_ru.properties");

        String enLine = value(en, "startup.database.path.server");
        String ruLine = value(ru, "startup.database.path.server");

        assertFalse("the MySQL line still calls the server a local file: " + enLine,
                enLine.toLowerCase(java.util.Locale.ROOT).contains("local file"));
        assertFalse("the MySQL line still calls the server a local file: " + ruLine,
                ruLine.toLowerCase(java.util.Locale.ROOT).contains("локальный файл"));

        // and the JDBC suffix is not what it is handed any more
        String source = read("core/src/main/java/com/griefcraft/lwc/LWC.java");
        String body = methodBody(source, "public void load()");

        assertFalse("the server line still receives getDatabasePath(), which answers the JDBC suffix "
                        + "(\"//host/database\"):\n" + body,
                body.contains("startup.database.path.server\", Database.DefaultType, physicalDatabase.getDatabasePath()"));
    }

    private static String value(String properties, String key) {
        for (String line : properties.replace("\r\n", "\n").split("\n")) {
            if (line.startsWith(key + "=")) {
                return line;
            }
        }

        return "";
    }

    private static String methodBody(String source, String declaration) {
        int start = source.indexOf(declaration);

        if (start < 0) {
            return null;
        }

        int open = source.indexOf('{', start);

        if (open < 0) {
            return null;
        }

        int depth = 0;

        for (int index = open; index < source.length(); index++) {
            char current = source.charAt(index);

            if (current == '{') {
                depth++;
            } else if (current == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, index + 1);
                }
            }
        }

        return source.substring(open);
    }

    private static String read(String path) throws Exception {
        File file = file(path);
        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;

            while ((read = stream.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }

    private static File file(String path) {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + path);

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException(path + " was not found from " + new File("").getAbsolutePath());
    }
}
