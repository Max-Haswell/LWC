package com.griefcraft.sql;

import org.junit.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * A fresh install has to end up with a schema.
 * <p/>
 * {@code PhysDB.load()} collects the answers of its migration steps and only
 * creates the tables when none of them was rejected. The flag that collects them
 * was combined with {@code &=} against "this step failed", so the very first
 * successful step - always the case on a database that is empty, where the 3.01
 * and 3.02 steps have nothing to convert - turned it into "the migration
 * failed": the tables were never created, {@code load()} threw, and LWC disabled
 * itself with a message about a broken database connection on an install whose
 * connection was perfectly fine.
 * <p/>
 * The tests before this one re-implemented the rule and checked the source text,
 * which is why they passed while every fresh install failed. This one runs
 * {@code load()} itself, against a real (in-memory) SQLite database.
 */
public class FreshSchemaCreationTest {

    @Test
    public void aFreshDatabaseGetsItsTables() throws Exception {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");

        try {
            PhysDB database = new PhysDB(Database.Type.SQLite);
            database.setConnection(connection);
            database.setPrefix("lwc_");

            try {
                database.load();
            } catch (RuntimeException e) {
                fail("a fresh install must create its schema, but load() threw: " + e.getMessage());
            }

            for (String table : new String[]{"lwc_protections", "lwc_history", "lwc_internal"}) {
                assertTrue(table + " was not created on a fresh database", exists(connection, table));
            }

            // the schema version row is what the next start reads
            assertTrue("the database version was not stored", version(connection) > 0);

            // the LWC3 integer "flags" column must not be part of a schema this
            // build creates: step 4.0.0_5 looks for it and tries to drop it, and
            // an engine without ALTER ... DROP COLUMN (SQLite before 3.35) then
            // reports a failed migration on the SECOND start
            assertFalse("the new schema still declares the dead LWC3 flags column, "
                            + "so step 4.0.0_5 trips over the schema this build just created",
                    hasColumn(connection, "lwc_protections", "flags"));
        } finally {
            connection.close();
        }
    }

    @Test
    public void aSecondStartKeepsTheSchema() throws Exception {
        Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:");

        try {
            PhysDB first = new PhysDB(Database.Type.SQLite);
            first.setConnection(connection);
            first.setPrefix("lwc_");
            first.load();

            // the upgrade steps of the next start run against tables that exist
            // and are complete: none of them may report a rejection
            PhysDB second = new PhysDB(Database.Type.SQLite);
            second.setConnection(connection);
            second.setPrefix("lwc_");

            try {
                second.load();
            } catch (RuntimeException e) {
                fail("the second start rejected a migration on a complete schema: " + e.getMessage());
            }

            assertTrue(exists(connection, "lwc_protections"));
        } finally {
            connection.close();
        }
    }

    private static boolean hasColumn(Connection connection, String table, String column) throws Exception {
        Statement statement = connection.createStatement();

        try {
            statement.executeQuery("SELECT " + column + " FROM " + table + " LIMIT 1").close();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            statement.close();
        }
    }

    private static boolean exists(Connection connection, String table) throws Exception {
        Statement statement = connection.createStatement();

        try {
            statement.executeQuery("SELECT COUNT(*) FROM " + table).close();
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            statement.close();
        }
    }

    private static int version(Connection connection) throws Exception {
        Statement statement = connection.createStatement();

        try {
            ResultSet result = statement.executeQuery("SELECT value FROM lwc_internal WHERE name = 'version'");
            return result.next() ? Integer.parseInt(result.getString(1)) : 0;
        } finally {
            statement.close();
        }
    }
}
