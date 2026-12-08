package com.griefcraft.lwc;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The protection cache may only be touched from the server thread.
 * <p/>
 * Two commands work off the main thread and both rebuild the cache when they
 * are done:
 * <ul>
 * <li>{@code /lwc admin cleanup} - an async task that deletes stale
 * protections;</li>
 * <li>{@code /lwc admin backup restore} - an async task that re-registers every
 * protection in the backup file.</li>
 * </ul>
 * The cache itself ({@code LRUCache} / {@code WeakLRUCache}) is a plain
 * {@link java.util.LinkedHashMap} in access order, read and written by the main
 * thread on every block interaction. Clearing it from another thread corrupts
 * it (an infinite loop inside {@code resize()}, or a
 * {@code ConcurrentModificationException} in the middle of a player's click).
 * <p/>
 * The clear path was fixed first ({@code clearCacheSafely()}). The fill path -
 * {@code precache()} adding the rows it just read back into the cache - kept
 * writing from the calling thread, which is the same defect one step later: a
 * restore could corrupt the cache, and the protections it "precached" were not
 * reliably visible.
 * <p/>
 * This test is a source scan: it fails if {@code precache()} ever goes back to
 * adding to the cache directly instead of going through the main-thread helper.
 */
public class CacheThreadSafetySourceTest {

    @Test
    public void precacheFillsTheCacheOnTheMainThread() throws Exception {
        String source = read(PhysDBSource());

        String precache = methodBody(source, "public void precache()");

        assertTrue("precache() must exist - the scan found nothing to check", precache != null);

        assertFalse("precache() adds to the protection cache from its own (possibly "
                        + "asynchronous) thread. Route it through fillCacheSafely() so the write "
                        + "happens on the server thread:\n" + precache,
                precache.contains("cache.addProtection("));

        assertTrue("precache() no longer calls fillCacheSafely(), so the protections it reads "
                        + "are cached from the calling thread again",
                precache.contains("fillCacheSafely("));

        // the two helpers have to keep hopping to the main thread
        String clear = methodBody(source, "private static void clearCacheSafely(");
        String fill = methodBody(source, "private static void fillCacheSafely(");

        assertTrue("clearCacheSafely() does not test isPrimaryThread() any more",
                clear != null && clear.contains("isPrimaryThread()") && clear.contains("callSyncMethod("));

        assertTrue("fillCacheSafely() does not test isPrimaryThread() any more",
                fill != null && fill.contains("isPrimaryThread()") && fill.contains("callSyncMethod("));
    }

    /**
     * Extracts the body of a method from its declaration up to the closing brace
     * of the method, using brace counting. Returns null when the declaration is
     * not in the source.
     */
    private static String methodBody(String source, String declaration) {
        int start = source.indexOf(declaration);

        if (start < 0) {
            return null;
        }

        int open = source.indexOf('{', start);

        if (open < 0) {
            return null;
        }

        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            // crude but enough: the sources this runs on contain no braces inside
            // string literals of the methods under test
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        return source.substring(open);
    }

    private static File PhysDBSource() {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "sql" + File.separator + "PhysDB.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("PhysDB.java was not found from " + new File("").getAbsolutePath()
                + " - the scan would prove nothing");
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

    @Test
    public void theBraceScannerFindsTheBody() {
        // if this stops working the checks above pass for the wrong reason
        String body = methodBody("void a() { int x = 1; } void b() { }", "void a()");

        assertTrue(body != null && body.contains("int x = 1"));
        assertFalse(body.contains("void b()"));

        List<String> unused = new ArrayList<String>();
        assertTrue(unused.isEmpty());
    }
}
