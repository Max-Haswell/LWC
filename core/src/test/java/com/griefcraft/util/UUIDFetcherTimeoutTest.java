package com.griefcraft.util;

import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The Mojang name lookup has to give up.
 * <p/>
 * {@code UUIDRegistry.getUUID()} turns a stored player name into a UUID, and it
 * is reached from the main server thread: an access check, {@code /lwc admin
 * find}, the limits lookup and the name -> UUID pass during startup all call it.
 * The HTTP connection it uses had no timeout, and {@code URLConnection}'s
 * default is "wait forever" - so a Mojang endpoint that accepted the connection
 * and then stopped answering froze the entire server, not just that one lookup.
 * <p/>
 * This is a source scan: the defect is a missing line, and there is no seam in
 * the class to assert on without a network.
 */
public class UUIDFetcherTimeoutTest {

    @Test
    public void theLookupGivesUp() throws Exception {
        String source = read("UUIDFetcher.java");

        assertTrue("the lookup sets no connect timeout, so an unreachable host blocks the "
                        + "main thread forever", source.contains("setConnectTimeout("));

        assertTrue("the lookup sets no read timeout, so a host that stops answering mid-response "
                        + "blocks the main thread forever", source.contains("setReadTimeout("));

        // once, right where the timeouts are set - a second place would be easy to
        // forget, and it is exactly how this defect came back before
        int open = source.indexOf("openConnection()");
        int connect = source.indexOf("setConnectTimeout(");

        assertTrue("the connection is opened more than once", open > 0
                && source.indexOf("openConnection()", open + "openConnection()".length()) < 0);

        assertTrue("the timeout is set before the connection is opened, which is too early to matter",
                connect > open);
    }

    /**
     * The reverse lookup (UUID -> name) is the same class of defect.
     * <p/>
     * {@code NameFetcher} is reached from {@code UUIDRegistry.getName()}, which
     * /lwc history, /lwc info and the owner column of every protection call - on
     * the main thread. It had neither timeout, so a stalled sessionserver froze
     * the server exactly like the profile endpoint did.
     */
    @Test
    public void theReverseLookupGivesUpToo() throws Exception {
        String source = read("NameFetcher.java");

        assertTrue("NameFetcher sets no connect timeout", source.contains("setConnectTimeout("));
        assertTrue("NameFetcher sets no read timeout", source.contains("setReadTimeout("));

        int open = source.indexOf("openConnection()");

        assertTrue("the timeouts are set before the connection is opened, which is too early to matter",
                source.indexOf("setConnectTimeout(") > open);
    }

    /**
     * Both directions of the lookup have to remember what the API answered.
     * <p/>
     * getName() used to return a fetched name without caching it, so every later
     * lookup for the same UUID (each /lwc info, each history line, the owner of
     * every protection) went back to sessionserver.mojang.com - on the main
     * thread. Same for a UUID the API does not know: an offline-mode server
     * asked again for every message.
     * <p/>
     * A source scan: the lookup goes through the static Bukkit server, which a
     * unit test cannot provide.
     */
    @Test
    public void theReverseLookupRemembersWhatItLearned() throws Exception {
        String source = read("UUIDRegistry.java");

        int getName = source.indexOf("public static String getName(UUID uuid)");

        assertTrue("getName(UUID) is gone", getName > 0);

        // a hit is cached before it is returned
        int fetched = source.indexOf("String fetched = results.get(uuid);", getName);

        assertTrue("the fetched name is not read into a variable", fetched > getName);

        int cache = source.indexOf("updateCache(uuid, fetched);", fetched);

        assertTrue("the fetched name is returned without being cached, so the next lookup asks "
                + "Mojang again for the same player", cache > fetched);

        // a miss is remembered, so an offline-mode UUID is asked about once
        assertTrue("an unknown UUID is not remembered: every message re-queries the API",
                source.contains("unresolvedUUIDs.add(uuid);"));

        assertTrue("a UUID that was learned later is not cleared from the miss set",
                source.contains("unresolvedUUIDs.remove(uuid);"));
    }

    private static String read(String name) throws Exception {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "util" + File.separator + name);

            if (file.isFile()) {
                return read(file);
            }
        }

        // JUnit 4.10 has no assumeTrue(String, boolean); the reason goes to the log
        System.out.println("UUIDFetcherTimeoutTest: " + name + " is not checked out - nothing to scan");
        Assume.assumeTrue(false);

        return null;
    }

    private static String read(File file) throws Exception {
        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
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
