package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The update check result can be read back without asking GitHub again.
 * <p/>
 * On an up-to-date server the console stays silent by design: the notice is
 * printed only when a newer release exists. That is correct, but it makes "no
 * update" indistinguishable from "the check never worked", and an admin has no
 * way to tell the two apart. {@code /lwc admin debug} reports the answer instead.
 * <p/>
 * It has to report the <b>cached</b> answer. The command runs on the main thread
 * and the check itself is a network call with a five second timeout - doing it
 * there would stall the server tick.
 */
public class UpdateCheckStateTest {

    @Test
    public void noResultBeforeTheCheckHasRun() {
        Updater updater = new Updater();

        assertFalse("a fresh Updater claims a check already finished", updater.hasChecked());
        assertNull("a fresh Updater has a latest release out of nowhere", updater.getLastKnownLatest());
    }

    @Test
    public void theDebugOutputReadsTheCacheAndDoesNotHitTheNetwork() throws Exception {
        String source = read("AdminDebug.java");

        String body = source.substring(source.indexOf("private static String describeUpdateCheck(LWC lwc) {"));
        body = body.substring(0, body.indexOf("\n    }", body.indexOf("return \"up to date")));

        assertFalse("describeUpdateCheck() calls getLatestVersion(): a five second network "
                        + "call inside a command stalls the server tick",
                body.contains("getLatestVersion()"));

        assertTrue("describeUpdateCheck() no longer reads the cached result",
                body.contains("getLastKnownLatest()"));

        assertTrue("describeUpdateCheck() has to tell \"not run yet\" apart from \"unreachable\"",
                body.contains("hasChecked()"));
    }

    @Test
    public void theVersionCommandDoesNotBlockTheMainThread() throws Exception {
        String source = read("AdminVersion.java");

        // the command runs on the main server thread; the lookup is an HTTP
        // request with a five second connect timeout and a five second read
        // timeout, so an unreachable host froze the server for up to ten seconds
        String body = source.substring(source.indexOf("public void onCommand(LWCCommandEvent event)"));

        assertFalse("the version command asks GitHub on the main thread again: an "
                        + "unreachable host freezes the server tick for up to ten seconds",
                body.contains("updater.getLatestVersion()"));

        assertTrue("the command no longer uses the answer of the startup check",
                body.contains("hasChecked()") && body.contains("getLastKnownLatest()"));

        assertTrue("the command does not move the lookup off the main thread",
                body.contains("scheduleAsyncDelayedTask("));

        assertTrue("the reply has to come back to the main thread: sendLocale() "
                        + "touches the Bukkit API", body.contains("scheduleSyncDelayedTask("));
    }

    @Test
    public void theCheckStoresItsAnswer() throws Exception {
        String source = read("Updater.java");

        assertTrue("checkForUpdate() no longer stores the release it saw, so the debug "
                        + "output has nothing to report",
                source.contains("lastKnownLatest = latest;"));

        // volatile: written on the async task, read from the command thread
        assertTrue("lastKnownLatest is not volatile, so a command thread may never see it",
                source.contains("private volatile Version lastKnownLatest"));
    }

    private static String read(String name) throws Exception {
        java.io.File file = null;

        for (String prefix : new String[]{"", ".." + java.io.File.separator, ".." + java.io.File.separator + ".." + java.io.File.separator}) {
            for (String path : new String[]{
                    "core" + java.io.File.separator + "src" + java.io.File.separator + "main" + java.io.File.separator
                            + "java" + java.io.File.separator + "com" + java.io.File.separator + "griefcraft"
                            + java.io.File.separator + "util" + java.io.File.separator + name,
                    "core" + java.io.File.separator + "src" + java.io.File.separator + "main" + java.io.File.separator
                            + "java" + java.io.File.separator + "com" + java.io.File.separator + "griefcraft"
                            + java.io.File.separator + "modules" + java.io.File.separator + "admin"
                            + java.io.File.separator + name}) {
                java.io.File candidate = new java.io.File(prefix + path);

                if (candidate.isFile()) {
                    file = candidate;
                    break;
                }
            }

            if (file != null) {
                break;
            }
        }

        if (file == null) {
            throw new IllegalStateException(name + " was not found - the scan would prove nothing");
        }

        java.io.FileInputStream stream = new java.io.FileInputStream(file);

        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }
}
