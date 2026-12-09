package com.griefcraft.sql;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * An engine that does not know {@code ALTER TABLE ... DROP COLUMN} is not a
 * failed migration.
 * <p/>
 * The syntax is SQL 2003, but SQLite only added it in 3.35.0 (2021) and MySQL in
 * 5.6. On anything older the step answered
 * <code>near "DROP": syntax error</code>, which was read as "this step was
 * rejected" - so {@code load()} threw, the plugin disabled itself, and it did so
 * on every single start. That is exactly what a 4.5.96 startup log showed.
 * <p/>
 * The column staying behind costs nothing: the rights and flags live in the JSON
 * {@code data} column since 4.0, every INSERT names its columns, and nothing
 * reads {@code flags} any more.
 */
public class UnsupportedAlterTest {

    @Test
    public void theSqliteAnswerIsRecognised() throws Exception {
        assertTrue(unsupported("near \"DROP\": syntax error"));
    }

    @Test
    public void theMySqlAnswerIsRecognised() throws Exception {
        assertTrue(unsupported("You have an error in your SQL syntax; check the manual that "
                + "corresponds to your MySQL server version for the right syntax to use near "
                + "'DROP COLUMN flags' at line 1"));
    }

    @Test
    public void aRealRefusalIsNotMistakenForAMissingSyntax() throws Exception {
        // these must keep failing the step: the column is still there and the
        // reason is something the admin can fix
        assertFalse("a locked database file must still be reported",
                unsupported("database is locked"));

        assertFalse("an index still covering the column must still be reported",
                unsupported("error in index in10 after drop column: no such column: flags"));

        assertFalse("a user without ALTER rights must still be reported",
                unsupported("ALTER command denied to user 'lwc'@'localhost' for table 'lwc_protections'"));

        assertFalse("a missing table is not a syntax problem",
                unsupported("no such table: lwc_protections"));

        assertFalse(unsupported(null));
    }

    /**
     * The helper is private: it is only ever reached from the migration step, so
     * the test asks for it the same way.
     */
    private static boolean unsupported(String reason) throws Exception {
        Method method = PhysDB.class.getDeclaredMethod("isUnsupportedAlter", String.class);
        method.setAccessible(true);

        return (Boolean) method.invoke(null, reason);
    }
}
