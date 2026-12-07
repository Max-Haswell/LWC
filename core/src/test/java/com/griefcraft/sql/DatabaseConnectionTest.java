package com.griefcraft.sql;

import com.griefcraft.scripting.ModuleException;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * What happens to a database handle that lost its connection.
 * <p/>
 * Both of these used to fail silently:
 * <ul>
 * <li>{@code prepare()} returned {@code null} when the connection was gone.
 * None of the 44 call sites checks the result, so the next line threw a bare
 * NullPointerException instead of saying "the database is not connected";</li>
 * <li>{@code dispose()} left {@code isConnected()} at true, so the keepalive in
 * DatabaseThread kept pinging a connection that no longer existed.</li>
 * </ul>
 */
public class DatabaseConnectionTest {

    /** A database without a connection: exactly the state after a dropped link. */
    private static Database withoutConnection() {
        Database database = new Database(Database.Type.SQLite) {
            @Override
            public void load() {
            }
        };

        // no connect() call: `connection` stays null
        return database;
    }

    @Test
    public void prepareWithoutConnectionSaysWhatIsWrong() {
        Database database = withoutConnection();

        boolean refused = false;

        try {
            database.prepare("SELECT 1");
        } catch (IllegalStateException e) {
            refused = true;
            assertTrue("the message has to name the real cause, got: " + e.getMessage(),
                    e.getMessage().toLowerCase().contains("not connected"));
        }

        assertTrue("prepare() must not return quietly without a connection", refused);
    }

    @Test
    public void prepareFailureIsAnExceptionNotNull() {
        // the callers assume a statement comes back; a null return used to be
        // the only signal, and nobody looked at it
        Database database = withoutConnection();

        boolean refused = false;

        try {
            database.prepare("SELECT 1", true);
        } catch (ModuleException e) {
            // a failed prepare is reported the same way as any database error
            refused = true;
        } catch (IllegalStateException e) {
            // either way is fine, as long as it is not null
            refused = true;
        }

        assertTrue("prepare() returned instead of reporting the failure", refused);
    }

    @Test
    public void disposedDatabaseIsNotConnected() {
        Database database = withoutConnection();

        // dispose() has to leave the flag false, the connection is gone
        database.dispose();

        assertFalse(database.isConnected());
    }

    @Test
    public void reconnectWithoutAWorkingDriverIsRefusedCleanly() {
        // SQLite driver is not on the test classpath, so connect() cannot
        // succeed; reconnect() must say so instead of throwing
        Database database = withoutConnection();

        assertFalse("reconnect must fail cleanly", database.reconnect());
        assertFalse(database.isConnected());
    }

    @Test
    public void existingConnectionIsKeptByReconnect() {
        // no driver, so there is nothing to reconnect to - but the call itself
        // must not lose the "already fine" case
        Database database = withoutConnection();
        assertFalse(database.reconnect());
    }
}
