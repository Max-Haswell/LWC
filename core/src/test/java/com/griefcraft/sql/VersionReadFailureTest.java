package com.griefcraft.sql;

import com.griefcraft.scripting.ModuleException;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Reading the stored schema version.
 * <p/>
 * {@code loadDatabaseVersion()} used to wrap the SELECT <em>and</em> the "no
 * such row" branch in a single {@code catch (Exception)}: a table that could
 * not be read (locked file, dropped connection, missing table) reached the same
 * handler as "the version row does not exist". The handler then inserted a
 * fresh row - and its own failure was swallowed by an empty catch - so the
 * in-memory version stayed 0 and every migration step ran again on the next
 * start: dropping and recreating indexes, converting the 3.x rights table, and
 * rewriting core.yml each time.
 * <p/>
 * An unreadable version is a broken database, not a fresh one, so it has to be
 * reported; a version row that is simply absent is the only case that may be
 * created.
 */
public class VersionReadFailureTest {

    @Test
    public void anUnreadableVersionIsReportedAndNotRecreated() throws Exception {
        Recorder recorder = new Recorder(Outcome.SELECT_FAILS, 0);

        try {
            recorder.database.loadDatabaseVersion();

            fail("a version row that exists but cannot be read was treated as a fresh "
                    + "database: the version stayed at the old value and every migration "
                    + "step would run again on the next start");
        } catch (ModuleException expected) {
            // the message must name the reason, not just "the query failed"
            assertTrue("the reported failure does not carry the SQL error: " + expected.getMessage(),
                    String.valueOf(expected.getMessage()).contains("database is locked"));
        }

        assertEquals("an unreadable version must not be answered as version 0",
                0, version(recorder.database));
        assertFalse("a database whose version cannot be read must not get a second "
                        + "version row inserted: " + recorder.statements,
                recorder.count("INSERT INTO lwc_internal") > 0);
    }

    @Test
    public void aMissingRowIsStillCreated() throws Exception {
        Recorder recorder = new Recorder(Outcome.NO_ROWS, 0);

        assertEquals(0, recorder.database.loadDatabaseVersion());
        assertEquals("a database without a version row has to store one, otherwise "
                        + "every migration counts as \"not yet stored\" and runs again",
                1, recorder.count("INSERT INTO lwc_internal"));
    }

    @Test
    public void aNonNumericRowKeepsTheVersionAndIsNotDuplicated() throws Exception {
        Recorder recorder = new Recorder(Outcome.GARBAGE, 0);

        assertEquals(0, recorder.database.loadDatabaseVersion());
        assertEquals("a hand-edited version row used to make the code insert a *second* "
                        + "row: " + recorder.statements,
                0, recorder.count("INSERT INTO lwc_internal"));
    }

    private static int version(PhysDB database) throws Exception {
        Field field = PhysDB.class.getDeclaredField("databaseVersion");
        field.setAccessible(true);

        return ((Integer) field.get(database)).intValue();
    }

    /**
     * What the fake database answers to the version SELECT.
     */
    private enum Outcome {
        /** executeQuery() throws, like a locked file or a missing table */
        SELECT_FAILS,
        /** the query runs and returns no row */
        NO_ROWS,
        /** a row is there but its value is not a number */
        GARBAGE
    }

    private static final class Recorder {
        private final PhysDB database = new PhysDB();
        private final List<String> statements = new ArrayList<String>();

        private Recorder(Outcome outcome, int rowsUpdated) {
            database.connection = connection(outcome, rowsUpdated, statements);
            database.prefix = "lwc_";
        }

        private int count(String start) {
            int found = 0;

            for (String sql : statements) {
                if (sql.startsWith(start)) {
                    found++;
                }
            }

            return found;
        }
    }

    private static Connection connection(final Outcome outcome, final int rowsUpdated, final List<String> statements) {
        return (Connection) Proxy.newProxyInstance(
                VersionReadFailureTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                new InvocationHandler() {
                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                        if (!method.getName().equals("prepareStatement")) {
                            Class<?> type = method.getReturnType();
                            return type == boolean.class ? Boolean.FALSE : null;
                        }

                        final String sql = (String) args[0];
                        statements.add(sql);

                        return Proxy.newProxyInstance(
                                VersionReadFailureTest.class.getClassLoader(),
                                new Class<?>[]{PreparedStatement.class},
                                new InvocationHandler() {
                                    public Object invoke(Object p, java.lang.reflect.Method m, Object[] a) throws Throwable {
                                        Class<?> type = m.getReturnType();

                                        if (m.getName().equals("executeUpdate")) {
                                            return Integer.valueOf(sql.startsWith("UPDATE") ? rowsUpdated : 1);
                                        }

                                        if (m.getName().equals("executeQuery")) {
                                            if (outcome == Outcome.SELECT_FAILS) {
                                                throw new SQLException("database is locked");
                                            }

                                            return resultSet(outcome);
                                        }

                                        if (m.getName().equals("toString")) {
                                            return sql;
                                        }

                                        return type == boolean.class ? Boolean.FALSE
                                                : type == int.class ? Integer.valueOf(0)
                                                : null;
                                    }
                                });
                    }
                });
    }

    private static ResultSet resultSet(final Outcome outcome) {
        return (ResultSet) Proxy.newProxyInstance(
                VersionReadFailureTest.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},
                new InvocationHandler() {
                    private boolean consumed = false;

                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                        Class<?> type = method.getReturnType();

                        if (method.getName().equals("next")) {
                            if (outcome == Outcome.NO_ROWS || consumed) {
                                return Boolean.FALSE;
                            }

                            consumed = true;

                            return Boolean.TRUE;
                        }

                        if (method.getName().equals("getString")) {
                            // truncated by a hand edit, or a column saved as text
                            return outcome == Outcome.GARBAGE ? "not-a-version" : "0";
                        }

                        return type == boolean.class ? Boolean.FALSE
                                : type == int.class ? Integer.valueOf(0)
                                : null;
                    }
                });
    }
}
