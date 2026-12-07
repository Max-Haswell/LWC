package com.griefcraft.sql;

import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * "Not connected" has two meanings for the keepalive thread.
 * <p/>
 * {@link com.griefcraft.util.DatabaseThread} is created right before
 * {@code LWC.load()} connects the database, so for that whole window
 * {@code isConnected()} is false without anything being wrong. The thread used
 * to reconnect on that state as well, which built a second PhysDB (with its own
 * autoCommit, prepare() and load()) next to the one the main thread was still
 * connecting.
 * <p/>
 * The flag that separates the two states is checked on the declaration and by
 * its default, because the race needs a live server to be observed.
 */
public class DatabaseStartupStateTest {

    private static boolean started(Object database) throws Exception {
        Field field = Database.class.getDeclaredField("started");
        field.setAccessible(true);

        return field.getBoolean(database);
    }

    @Test
    public void afreshDatabaseIsNotStartedYet() {
        PhysDB database = new PhysDB(Database.Type.SQLite);

        assertFalse("the keepalive thread must not reconnect before the first connect", database.isStarted());
        assertFalse(database.isConnected());
    }

    @Test
    public void markStartedIsWhatTheKeepaliveThreadLooksAt() throws Exception {
        PhysDB database = new PhysDB(Database.Type.SQLite);
        database.markStarted();

        assertTrue(database.isStarted());
        assertTrue("the flag is read from another thread", java.lang.reflect.Modifier.isVolatile(
                Database.class.getDeclaredField("started").getModifiers()));
    }

    @Test
    public void theFlagSurvivesTheConstructor() throws Exception {
        PhysDB database = new PhysDB();

        assertFalse(started(database));
    }
}
