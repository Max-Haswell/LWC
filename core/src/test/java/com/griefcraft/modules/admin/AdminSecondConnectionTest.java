package com.griefcraft.modules.admin;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The admin commands that open a second database connection have to check it.
 * <p/>
 * {@code PhysDB.connect()} answers "this did not work" and leaves the connection
 * null - it does not throw. Two of the bulk commands create their own handle
 * because they stream a whole table, and one of them ignored the answer:
 * {@code /lwc admin cleanup} then dereferenced {@code getConnection()} twice and
 * landed in its own catch, which reported
 * {@code "Exception caught during cleanup: null"}. That line says nothing about
 * the second connection being the thing that failed, which on MySQL is the usual
 * complaint (max_connections, a server that went away) - and the cleanup had
 * already told the admin it started.
 * <p/>
 * A source scan, because both commands need a live server and a second
 * connection to exercise. Every {@code new PhysDB()} followed by
 * {@code .connect()} has to look at the answer.
 */
public class AdminSecondConnectionTest {

    private static final String[] COMMANDS = {"AdminCleanup.java", "BackupManager.java"};

    @Test
    public void everySecondConnectionIsChecked() throws Exception {
        for (String name : COMMANDS) {
            String source = read(name);
            int connect = source.indexOf(".connect()");

            assertTrue(name + " no longer connects a second handle at all - the scan would prove nothing",
                    connect >= 0);

            // the check has to come before the first use of the connection
            boolean checked = conditionalConnect(source, connect);

            assertTrue("the second database handle in " + name + " is connected without checking the "
                            + "answer: connect() returns FALSE and leaves the connection null, so every "
                            + "later use throws an NPE that reads like an unrelated failure",
                    checked);

            // and the failure has to be reported instead of swallowed
            int body = source.indexOf('{', connect);
            String failure = source.substring(body < 0 ? connect : body,
                    Math.min(source.length(), connect + 400));

            assertTrue("the failed second connection in " + name + " is not reported to the caller",
                    failure.contains("sendMessage(") || failure.contains("ServerLanguage.message("));
        }
    }

    @Test
    public void theCleanupDoesNotLoopOnTheMainHandleWithoutChecking() throws Exception {
        String source = read("AdminCleanup.java");
        String run = source.substring(source.indexOf("public void run()"));

        // the async task is queued by the command, so the handle can be gone by
        // the time it starts: every use inside run() has to be behind the check
        int check = run.indexOf("lwc.getPhysicalDatabase() == null");

        assertTrue("the cleanup task uses the database without checking it is still there", check >= 0);

        int firstUse = run.indexOf("getPhysicalDatabase().getProtectionCount()");

        assertTrue("the protection count is read before the null check", firstUse > check);
        assertFalse("the second connection is opened without a null check on the main handle",
                run.indexOf("new PhysDB()") < check);
    }

    /**
     * Does the {@code .connect()} call at the given index sit in an
     * {@code if (… connect())} statement?
     * <p/>
     * The text searched for is the cast-free call itself; the statement reads
     * {@code if (!database.connect())}, so the "!" is one character before the
     * dot and the "if (" a few before that. Both spellings (a local variable or
     * a field) are accepted.
     */
    private static boolean conditionalConnect(String source, int connect) {
        int start = source.lastIndexOf(';', connect) + 1;
        int line = source.lastIndexOf('\n', connect) + 1;

        String statement = source.substring(Math.max(start, line), connect);

        return statement.contains("if (");
    }

    private static String read(String name) throws Exception {
        File file = null;

        for (String prefix : new String[]{"", ".." + File.separator,
                ".." + File.separator + ".." + File.separator}) {
            File candidate = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + (name.equals("BackupManager.java") ? "io" : "modules" + File.separator + "admin")
                    + File.separator + name);

            if (candidate.isFile()) {
                file = candidate;
                break;
            }
        }

        if (file == null) {
            throw new IllegalStateException(name + " was not found");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = new FileInputStream(file);

        try {
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

}
