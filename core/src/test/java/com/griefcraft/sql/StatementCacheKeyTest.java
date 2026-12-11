package com.griefcraft.sql;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * What the high level statement cache may remember.
 * <p/>
 * {@code Database.prepare(sql, true)} opens a statement with
 * {@code RETURN_GENERATED_KEYS} - only {@code saveHistory()} does, to read the
 * id of the row it just inserted. The cache is keyed on the SQL text alone, so
 * an INSERT prepared with that flag and then prepared again without it (or the
 * other way round - the flush thread and the main thread both save History)
 * used to hand back the statement prepared with the other flag, and
 * {@code getGeneratedKeys()} then threw "Generated keys not requested": that
 * History row lost its id and the failure escaped as a database error.
 * <p/>
 * Such statements also must not be kept at all: they cannot be shared, and each
 * one stayed open for the life of the connection.
 * <p/>
 * The test drives the real {@code prepare()} through a fake connection, so the
 * getters below are the ones the callers use.
 */
public class StatementCacheKeyTest {

    @Test
    public void generatedKeysStatementsAreNeverCached() throws Exception {
        FakeDatabase database = new FakeDatabase();

        database.prepare("INSERT INTO lwc_history VALUES (?)", true);

        assertTrue("a statement opened with RETURN_GENERATED_KEYS is not shareable (the "
                        + "caller reads its own keys) and must not be kept in the cache: "
                        + "every one of them stayed open for the life of the connection",
                cache(database).isEmpty());
    }

    @Test
    public void plainStatementsAreCached() throws Exception {
        FakeDatabase database = new FakeDatabase();

        Object first = database.prepare("SELECT 1");
        Object second = database.prepare("SELECT 1");

        assertSame("a plain statement has to be reused - that is the whole point "
                + "of the cache on SQLite", first, second);
        assertTrue(cache(database).containsKey("SELECT 1"));
    }

    @Test
    public void theTwoFlavoursDoNotShareAnEntry() throws Exception {
        FakeDatabase database = new FakeDatabase();

        Object plain = database.prepare("INSERT INTO lwc_history VALUES (?)");
        Object withKeys = database.prepare("INSERT INTO lwc_history VALUES (?)", true);

        assertFalse("prepare(sql, true) answered with the cached plain statement: "
                        + "getGeneratedKeys() would throw \"Generated keys not requested\" "
                        + "and saveHistory() lost that row's id",
                withKeys == plain);

        // the cache keeps the plain statement, which is still what a plain
        // prepare() has to get, and nothing else
        assertSame(plain, database.prepare("INSERT INTO lwc_history VALUES (?)"));
        assertSame(plain, cache(database).get("INSERT INTO lwc_history VALUES (?)"));
    }

    @Test
    public void thereIsNoSecondStatementReservationAnyMore() {
        // lockStatement()/releaseStatement() were never called by anything (the
        // full protection scan uses prepareUncached() instead), so the
        // "reservedStatement" branch in prepare() could only ever be true and
        // the private-copy path behind it was dead code. A statement that is
        // asked for twice has to be the cached one - that is the whole point of
        // the cache on SQLite.
        for (String name : new String[]{"lockStatement", "releaseStatement"}) {
            boolean found = false;

            for (java.lang.reflect.Method method : Database.class.getDeclaredMethods()) {
                if (method.getName().equals(name)) {
                    found = true;
                }
            }

            assertFalse("Database still declares " + name + "(), which nothing calls", found);
        }

        for (java.lang.reflect.Field field : Database.class.getDeclaredFields()) {
            assertFalse("Database still keeps the never-used reservedStatement field",
                    field.getName().equals("reservedStatement"));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cache(Database database) throws Exception {
        Field field = Database.class.getDeclaredField("statementCache");
        field.setAccessible(true);

        return (Map<String, Object>) field.get(database);
    }

    /**
     * A connection that hands out PreparedStatement proxies. Statements are
     * identity objects, which is all the cache and this test look at; a JDBC
     * driver cannot be used here (there is no database, and the plugin's own
     * driver is not on the test classpath).
     */
    private static Connection fakeConnection() {
        return (Connection) Proxy.newProxyInstance(
                StatementCacheKeyTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                new InvocationHandler() {
                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                        String name = method.getName();

                        if (name.equals("prepareStatement")) {
                            final boolean keys = args.length > 1;

                            return Proxy.newProxyInstance(
                                    StatementCacheKeyTest.class.getClassLoader(),
                                    new Class<?>[]{PreparedStatement.class},
                                    new InvocationHandler() {
                                        public Object invoke(Object p, java.lang.reflect.Method m, Object[] a) {
                                            if (m.getName().equals("toString")) {
                                                return keys ? "PreparedStatement(keys)" : "PreparedStatement";
                                            }

                                            Class<?> type = m.getReturnType();

                                            return type == boolean.class ? Boolean.FALSE
                                                    : type == int.class ? Integer.valueOf(0)
                                                    : null;
                                        }
                                    });
                        }

                        Class<?> type = method.getReturnType();

                        return type == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    /**
     * A Database with no server, no driver and no config behind it.
     */
    private static final class FakeDatabase extends Database {
        @Override
        public void load() {
            // nothing to load
        }

        @Override
        public PreparedStatement prepare(String sql, boolean returnGeneratedKeys) {
            if (connection == null) {
                connection = fakeConnection();
            }

            return super.prepare(sql, returnGeneratedKeys);
        }
    }
}
