package com.griefcraft.cache;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The bookkeeping of the two caches behind the protection cache.
 * <p/>
 * Both are read from the main thread and from asynchronous tasks (the admin
 * cleanup and backup restore walk every protection), so:
 * <ul>
 * <li>the read/write counters have to be atomic - a plain {@code reads++} loses
 * updates when two threads run it at once, and publishes a half written long on
 * a 32-bit JVM;</li>
 * <li>the max capacity is raised at runtime by
 * {@link ProtectionCache#increaseIfNecessary()} and compared from whichever
 * thread inserts, so it must not be final;</li>
 * <li>a weak value collected by the garbage collector must only evict the entry
 * it was stored for, never the value some other thread has since put under the
 * same key.</li>
 * </ul>
 * The counters are checked sequentially plus with a source scan: the caches are
 * plain {@link java.util.LinkedHashMap}s that are only safe to touch from one
 * thread at a time (see {@code CacheThreadSafetySourceTest}), so hammering them
 * from a test would prove the opposite of what LWC guarantees.
 */
public class CacheCountersTest {

    @Test
    public void lruCountsItsReadsAndWrites() {
        LRUCache<String, String> cache = new LRUCache<String, String>(10);

        cache.put("one", "1");
        cache.put("two", "2");
        cache.get("one");
        cache.get("missing");

        assertEquals(2, cache.getWrites());
        assertEquals(2, cache.getReads());
    }

    @Test
    public void weakCacheCountsItsReadsAndWrites() {
        WeakLRUCache<String, String> cache = new WeakLRUCache<String, String>(10);

        cache.put("one", "1");
        cache.put("two", "2");
        cache.get("one");
        cache.get("missing");

        assertEquals(2, cache.getWrites());
        assertEquals(2, cache.getReads());
    }

    @Test
    public void bothCountersAreAtomic() throws Exception {
        for (String name : new String[]{"LRUCache", "WeakLRUCache"}) {
            String source = stripComments(read(name));

            assertFalse(name + " increments its read counter with a plain ++ again:\n" + source,
                    source.contains("reads++"));

            assertFalse(name + " increments its write counter with a plain ++ again:\n" + source,
                    source.contains("writes++"));

            assertTrue(name + " does not use AtomicLong for its counters",
                    source.contains("new AtomicLong()"));
        }
    }

    @Test
    public void capacityOfTheWeakCacheCanBeRaised() {
        WeakLRUCache<String, String> cache = new WeakLRUCache<String, String>(2);

        // what ProtectionCache.adjustCacheSizes() does at runtime, from the main
        // thread while other threads insert
        cache.maxCapacity = 100;

        for (int i = 0; i < 50; i++) {
            cache.put("key" + i, "value" + i);
        }

        assertEquals(50, cache.size());
    }

    @Test
    public void aStaleReferenceDoesNotEvictAReplacement() {
        WeakLRUCache<String, String> cache = new WeakLRUCache<String, String>(10);

        cache.put("chest", "first");

        // the reference of an entry that was already replaced: the queue hands
        // it back after the garbage collection ran, and it must not take the
        // value a later put() installed for the same key with it
        cache.evictIfStale("chest", new Object());

        assertNotNull(cache.get("chest"));
        assertEquals("first", cache.get("chest"));
    }

    @Test
    public void aStaleReferenceDoesNotEvictAnUnrelatedKey() {
        WeakLRUCache<String, String> cache = new WeakLRUCache<String, String>(10);

        cache.put("first", "one");
        cache.put("second", "two");

        cache.evictIfStale("second", new Object());

        assertTrue(cache.containsKey("first"));
        assertTrue(cache.containsKey("second"));
    }

    /**
     * Drops comments, so a javadoc line that merely mentions the old shape does
     * not trip the scan.
     */
    private static String stripComments(String source) {
        StringBuilder builder = new StringBuilder();

        for (String line : source.split("\n")) {
            String trimmed = line.trim();

            if (trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")) {
                continue;
            }

            builder.append(line).append('\n');
        }

        return builder.toString();
    }

    private static String read(String name) throws Exception {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "cache" + File.separator + name + ".java");

            if (file.isFile()) {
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

        throw new IllegalStateException(name + ".java was not found from " + new File("").getAbsolutePath());
    }
}
