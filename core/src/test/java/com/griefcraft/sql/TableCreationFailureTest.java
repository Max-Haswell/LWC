package com.griefcraft.sql;

import org.junit.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Creating the schema.
 * <p/>
 * {@code Table.execute()} ran the one statement that creates a table on a fresh
 * install inside {@code catch (SQLException) { e.printStackTrace(); }}: the
 * failure was printed and reported to nobody. {@code PhysDB.load()} then carried
 * on and read a table that was never created, so a read-only database file, a
 * table owned by another database user or a prefix that is not valid SQL showed
 * up as "no such table: lwc_protections" from a completely unrelated query, with
 * a bare stack trace and no line naming the statement that failed.
 * <p/>
 * The answer of {@link Table#execute()} is what {@code load()} stops on, so it
 * has to be true only when the table is really there.
 */
public class TableCreationFailureTest {

    @Test
    public void aRejectedCreateTableIsReported() {
        Database database = fakeDatabase(true);

        assertFalse("execute() answered TRUE for a CREATE TABLE that was rejected: "
                        + "load() then reads a table that does not exist",
                table(database).execute());
    }

    @Test
    public void aSuccessfulCreateTableIsAccepted() {
        Database database = fakeDatabase(false);

        assertTrue("execute() answered FALSE for a CREATE TABLE that succeeded - a fresh "
                        + "install would refuse to start", table(database).execute());
    }

    private static Table table(Database database) {
        Table table = new Table(database, "protections");
        table.add(new Column("id"));

        return table;
    }

    private static Database fakeDatabase(final boolean fail) {
        final Database database = new PhysDB();
        database.setPrefix("lwc_");

        Connection connection = (Connection) Proxy.newProxyInstance(
                TableCreationFailureTest.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                new InvocationHandler() {
                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) throws Throwable {
                        if (method.getName().equals("createStatement")) {
                            return statement(fail);
                        }

                        Class<?> type = method.getReturnType();
                        return type == boolean.class ? Boolean.FALSE : null;
                    }
                });

        database.setConnection(connection);

        return database;
    }

    private static Statement statement(final boolean fail) {
        return (Statement) Proxy.newProxyInstance(
                TableCreationFailureTest.class.getClassLoader(),
                new Class<?>[]{Statement.class},
                new InvocationHandler() {
                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) throws Throwable {
                        if (method.getName().equals("executeUpdate")) {
                            if (fail) {
                                throw new SQLException("attempt to write a readonly database");
                            }

                            return Integer.valueOf(0);
                        }

                        if (method.getName().equals("toString")) {
                            return "statement";
                        }

                        Class<?> type = method.getReturnType();
                        return type == boolean.class ? Boolean.FALSE
                                : type == int.class ? Integer.valueOf(0)
                                : null;
                    }
                });
    }
}
