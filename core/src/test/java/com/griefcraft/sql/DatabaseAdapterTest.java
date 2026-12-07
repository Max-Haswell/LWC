package com.griefcraft.sql;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Which adapter a configured {@code database.adapter} resolves to.
 * <p/>
 * core.yml documents "sqlite, mysql or mariadb", and mariadb is meant to use the
 * MySQL adapter (same protocol). The plugin's own startup check, however,
 * compared the value with the literal "mysql" and fell back to SQLite for
 * everything else - so following the documentation silently ran LWC on a fresh
 * local SQLite file, where every protection of the server looked gone.
 */
public class DatabaseAdapterTest {

    /**
     * The decision loadDatabase() makes, written out: it now goes through
     * Database.Type.matchType() instead of a string comparison.
     */
    private static Database.Type resolve(String configured) {
        Database.Type type = configured == null ? null : Database.Type.matchType(configured.trim());

        return type == null ? Database.Type.SQLite : type;
    }

    @Test
    public void mariadbUsesTheMysqlAdapter() {
        assertEquals(Database.Type.MySQL, resolve("mariadb"));
        assertEquals(Database.Type.MySQL, resolve("MariaDB"));
        assertEquals(Database.Type.MySQL, resolve(" mysql "));
    }

    @Test
    public void sqliteStaysSqlite() {
        assertEquals(Database.Type.SQLite, resolve("sqlite"));
        assertEquals(Database.Type.SQLite, resolve("SQLite"));
    }

    @Test
    public void unknownValueFallsBackToTheLocalFile() {
        // an unreadable value must not leave LWC without any engine
        assertEquals(Database.Type.SQLite, resolve(""));
        assertEquals(Database.Type.SQLite, resolve(null));
        assertEquals(Database.Type.SQLite, resolve("postgres"));
    }

    @Test
    public void matchTypeAcceptsNull() {
        // /lwc setup database without a value used to throw from equalsIgnoreCase
        assertNull(Database.Type.matchType(null));
        assertNull(Database.Type.matchType("postgres"));
    }
}
