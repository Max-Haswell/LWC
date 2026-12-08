package com.griefcraft.sql;

import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The known protection counter may never go negative.
 * <p/>
 * {@code protectionCount} is the number {@code hasAllProtectionsCached()}
 * compares the cache size against, and that answer decides whether
 * {@code loadProtection()} is allowed to skip the database. A bulk removal
 * ({@code /lwc admin purge}, {@code expire}, {@code cleanup}) used to call
 * {@code protectionCount--} once per id of the list it was given, before the row
 * was deleted - so ids that were already gone drove the counter below zero.
 * <p/>
 * With a negative counter "cache.size() &gt;= protectionCount" is true for any
 * cache, including an empty one: LWC then believed every protection was already
 * cached and answered "no protection here" for locked blocks it had dropped, i.e.
 * they could be opened.
 */
public class ProtectionCountTest {

    private static int counter(PhysDB database) throws Exception {
        Field field = PhysDB.class.getDeclaredField("protectionCount");
        field.setAccessible(true);

        return field.getInt(database);
    }

    private static void setCounter(PhysDB database, int value) throws Exception {
        Field field = PhysDB.class.getDeclaredField("protectionCount");
        field.setAccessible(true);
        field.setInt(database, value);
    }

    @Test
    public void aBulkRemovalStopsAtZero() throws Exception {
        PhysDB database = new PhysDB(Database.Type.SQLite);

        setCounter(database, 5);

        // the list had ten ids, five of them already deleted by an earlier run
        database.decrementProtectionCount(10);

        assertEquals("the counter went below zero: a negative value makes "
                        + "hasAllProtectionsCached() answer \"everything is cached\" for any cache",
                0, counter(database));
    }

    @Test
    public void aSingleRemovalStillCounts() throws Exception {
        PhysDB database = new PhysDB(Database.Type.SQLite);

        setCounter(database, 3);
        database.decrementProtectionCount();

        assertEquals(2, counter(database));
    }

    @Test
    public void aNonPositiveAmountIsIgnored() throws Exception {
        PhysDB database = new PhysDB(Database.Type.SQLite);

        setCounter(database, 4);
        database.decrementProtectionCount(0);
        database.decrementProtectionCount(-7);

        assertEquals("only a real number of removed rows may change the counter",
                4, counter(database));
    }

    @Test
    public void anUntrustworthyCounterIsNeverComplete() throws Exception {
        // taken from hasAllProtectionsCached(): the only part before the LWC
        // singleton lookup, which a unit test has no instance for. The second
        // half of this test checks that the guard is really in that method.
        assertFalse("a negative counter must not be read as \"the cache is complete\": "
                        + "loadProtection() then skips the database and reports locked blocks as free",
                complete(-1, 0));
        assertFalse(complete(100, 0));
        assertTrue(complete(0, 0));
        assertTrue("a full cache is complete", complete(10, 10));
    }

    /**
     * @param protectionCount the counter
     * @param cacheSize       entries in the protection cache
     * @return what hasAllProtectionsCached() answers
     */
    private static boolean complete(int protectionCount, int cacheSize) {
        if (protectionCount < 0) {
            return false;
        }

        return cacheSize >= protectionCount;
    }

    @Test
    public void theGuardIsInTheMethod() throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        java.io.InputStream in = new java.io.FileInputStream(sourceFile());

        try {
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }
        } finally {
            in.close();
        }

        String source = new String(out.toByteArray(), "UTF-8");

        int start = source.indexOf("public boolean hasAllProtectionsCached() {");
        assertTrue("hasAllProtectionsCached() was not found - the scan proves nothing", start >= 0);

        String body = source.substring(start, Math.min(source.length(), start + 400));

        assertTrue("hasAllProtectionsCached() has to reject a negative counter itself: " + body,
                body.contains("protectionCount < 0"));
    }

    @Test
    public void theBulkRemovalCountsWhatTheDeleteRemoved() throws Exception {
        // fullRemoveProtections() used to decrement once per ID, before the
        // DELETE ran: a list with ids that were already gone (a second purge of
        // the same selection) counted them as removed too
        String source = read("lwc" + java.io.File.separator + "LWC.java");

        int start = source.indexOf("private void fullRemoveProtections(");
        assertTrue("fullRemoveProtections() was not found - the scan proves nothing", start >= 0);

        String body = source.substring(start, Math.min(source.length(), start + 3000));

        assertTrue("the bulk removal has to subtract the rows the DELETE actually "
                        + "affected, not one per id: " + body,
                body.contains("decrementProtectionCount(removed)"));

        assertFalse("the counter is decremented outside the batch again, so ids that "
                        + "were already deleted drive it negative: " + body,
                body.contains("decrementProtectionCount();"));
    }

    @Test
    public void clearingEveryProtectionClosesTheHistoryOnes() throws Exception {
        // /lwc admin clear protections deleted the rows only: the history rows
        // stayed ACTIVE, so /lwc history went on listing transactions for locks
        // that no longer exist, and the statement was closed on the happy path
        // only (a lost connection left it open)
        String source = read("sql" + java.io.File.separator + "PhysDB.java");

        int start = source.indexOf("public void removeAllProtections() {");
        assertTrue("removeAllProtections() was not found - the scan proves nothing", start >= 0);

        String body = source.substring(start, Math.min(source.length(), start + 1600));

        assertTrue("a protection that no longer exists must not leave an ACTIVE history "
                        + "row behind: " + body,
                body.contains("history SET status = "));
        assertTrue("the bulk DELETE still runs against a possibly null connection: " + body,
                body.contains("if (connection == null) {"));
        assertTrue("the statement has to be closed in a finally block: " + body,
                body.contains("} finally {"));
    }

    @Test
    public void aMissingBlockIsAccessible() throws Exception {
        // the interaction handlers reach canAccessProtection(player, block) with
        // whatever Bukkit handed them, including a block in an unloaded chunk
        String source = read("lwc" + java.io.File.separator + "LWC.java");

        int start = source.indexOf("public boolean canAccessProtection(Player player, Block block) {");
        assertTrue("canAccessProtection(Player, Block) was not found", start >= 0);

        String body = source.substring(start, Math.min(source.length(), start + 400));

        assertTrue("a null block / location has to answer \"accessible\" (nothing is protected "
                + "there) instead of throwing: " + body,
                body.contains("block == null"));
    }

    private static String read(String relative) throws Exception {
        java.io.File file = null;

        for (String prefix : new String[]{"", ".." + java.io.File.separator,
                ".." + java.io.File.separator + ".." + java.io.File.separator}) {
            java.io.File candidate = new java.io.File(prefix + "core" + java.io.File.separator + "src"
                    + java.io.File.separator + "main" + java.io.File.separator + "java"
                    + java.io.File.separator + "com" + java.io.File.separator + "griefcraft"
                    + java.io.File.separator + relative);

            if (candidate.isFile()) {
                file = candidate;
                break;
            }
        }

        if (file == null) {
            throw new IllegalStateException(relative + " was not found");
        }

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        java.io.InputStream in = new java.io.FileInputStream(file);

        try {
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }
        } finally {
            in.close();
        }

        return new String(out.toByteArray(), "UTF-8");
    }

    private static java.io.File sourceFile() {
        String[] prefixes = {"", ".." + java.io.File.separator,
                ".." + java.io.File.separator + ".." + java.io.File.separator};

        for (String prefix : prefixes) {
            java.io.File file = new java.io.File(prefix + "core" + java.io.File.separator + "src"
                    + java.io.File.separator + "main" + java.io.File.separator + "java"
                    + java.io.File.separator + "com" + java.io.File.separator + "griefcraft"
                    + java.io.File.separator + "sql" + java.io.File.separator + "PhysDB.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("PhysDB.java was not found");
    }
}
