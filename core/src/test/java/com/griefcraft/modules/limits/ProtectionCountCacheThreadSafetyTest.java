package com.griefcraft.modules.limits;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The limits count cache is touched by two threads.
 * <p/>
 * It is a plain {@link java.util.HashMap}. The server thread reads and adjusts it
 * on every placed block, while the bulk commands - {@code /lwc admin clear},
 * {@code /lwc admin cleanup}, {@code /lwc admin purge}, a backup restore - run in
 * an asynchronous task and then call {@code precache()} /
 * {@code refreshProtectionCount()}, which clear this cache from that task. Two
 * threads resizing one HashMap can spin forever inside {@code resize()} or lose an
 * entry, and a lost entry means the limit is checked against a count that no
 * longer exists.
 * <p/>
 * This is a source scan: every method that touches the map has to be
 * synchronized.
 */
public class ProtectionCountCacheThreadSafetyTest {

    @Test
    public void everyAccessorIsSynchronized() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/limits/ProtectionCountCache.java"));

        for (String declaration : new String[]{
                "Integer get(", "void put(", "void clear(", "int size(", "boolean adjust("}) {
            assertTrue(declaration + " must exist in the cache - the scan found nothing to check",
                    source.contains(declaration));
            assertTrue("the method declaring " + declaration + " is not synchronized, so a bulk command can "
                            + "clear the map while the server thread is adjusting it",
                    source.contains("synchronized " + declaration));
        }

        // expireIdle() walks the same two maps. It is called from put(), which
        // holds the lock - synchronizing it as well would only re-enter the same
        // monitor, but it must not be callable from an unsynchronized path.
        assertTrue("expireIdle() must exist", methodBody(source, "private void expireIdle(") != null);

        String put = methodBody(source, "public synchronized void put(");

        assertTrue("put() no longer sweeps idle entries", put != null && put.contains("expireIdle("));

        assertFalse("the idle sweep became a separate entry point that holds no lock",
                source.contains("public void expireIdle(") || source.contains("public synchronized void expireIdle("));
    }

    private static String methodBody(String source, String declaration) {
        int start = source.indexOf(declaration);

        if (start < 0) {
            return null;
        }

        int open = source.indexOf('{', start);
        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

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

    private static File sourceFile(String path) {
        String separator = File.separator;

        for (String prefix : new String[]{"", ".." + separator, ".." + separator + ".." + separator}) {
            File file = new File(prefix + path.replace("/", separator));

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException(path + " was not found from " + new File("").getAbsolutePath());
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
