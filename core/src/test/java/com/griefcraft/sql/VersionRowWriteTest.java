package com.griefcraft.sql;

import org.junit.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Storing the schema version when the row is missing.
 * <p/>
 * {@code setDatabaseVersion()} only issued an UPDATE. On a table without a
 * "version" row - a database imported from a dump, or one whose internal rows
 * were cleaned by hand - that touches zero rows and reports no error, so
 * {@code loadDatabaseVersion()} found nothing on the next start and every
 * migration ran again, and again, on each restart.
 */
public class VersionRowWriteTest {

    @Test
    public void aMissingRowIsInserted() throws Exception {
        Recorder recorder = new Recorder(0);

        recorder.database.setDatabaseVersion(7);

        assertEquals("an UPDATE that matched no row has to be followed by an INSERT, "
                        + "otherwise the version is never stored", 7, version(recorder.database));
        assertTrue("no INSERT was issued for the missing version row: "
                        + recorder.statements,
                recorder.sawStatementStartingWith("INSERT INTO lwc_internal"));
        assertTrue(recorder.sawStatementStartingWith("UPDATE lwc_internal"));
    }

    @Test
    public void anExistingRowIsOnlyUpdated() throws Exception {
        Recorder recorder = new Recorder(1);

        recorder.database.setDatabaseVersion(3);

        assertEquals(3, version(recorder.database));
        assertTrue(recorder.sawStatementStartingWith("UPDATE lwc_internal"));
        assertEquals("the version row existed, so nothing may be inserted: " + recorder.statements,
                0, recorder.count("INSERT INTO lwc_internal"));
    }

    private static int version(PhysDB database) throws Exception {
        java.lang.reflect.Field field = PhysDB.class.getDeclaredField("databaseVersion");
        field.setAccessible(true);

        return ((Integer) field.get(database)).intValue();
    }

    /**
     * Records the statements a real {@code setDatabaseVersion()} runs.
     */
    private static final class Recorder {
        private final PhysDB database = new PhysDB();
        private final List<String> statements = new ArrayList<String>();

        private Recorder(int rowsUpdated) {
            database.connection = connection(rowsUpdated, statements);
            database.prefix = "lwc_";
        }

        private boolean sawStatementStartingWith(String start) {
            for (String sql : statements) {
                if (sql.startsWith(start)) {
                    return true;
                }
            }

            return false;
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

    private static Connection connection(final int rowsUpdated, final List<String> statements) {
        return (Connection) Proxy.newProxyInstance(
                VersionRowWriteTest.class.getClassLoader(),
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
                                VersionRowWriteTest.class.getClassLoader(),
                                new Class<?>[]{PreparedStatement.class},
                                new InvocationHandler() {
                                    public Object invoke(Object p, java.lang.reflect.Method m, Object[] a) {
                                        Class<?> type = m.getReturnType();

                                        if (m.getName().equals("executeUpdate")) {
                                            return Integer.valueOf(sql.startsWith("UPDATE") ? rowsUpdated : 1);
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
}
