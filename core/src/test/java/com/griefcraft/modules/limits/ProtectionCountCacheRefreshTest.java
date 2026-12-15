package com.griefcraft.modules.limits;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotNull;

/**
 * The limits count cache is swept by idle time, and only {@code put()} refreshed
 * the timestamp. An entry nobody is ever rewritten - the whole read path of the
 * limit check - could sit untouched for 30 minutes while the player kept
 * placing blocks, turned stale, and vanished from the cache under them, forcing
 * a fresh COUNT(*) and putting the player back to the counting phase.
 * <p/>
 * {@code get()} is now a read that counts as a use: it refreshes the timestamp
 * of the entry it returns.
 */
public class ProtectionCountCacheRefreshTest {

    @Test
    public void readingAnEntryRefreshesItsTimestamp() throws Exception {
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put("Notch", -1, 5);

        long before = timestamp(cache, "notch:-1");

        Thread.sleep(5);

        assertTrue("the read must return the cached count", cache.get("Notch", -1) != null);

        long after = timestamp(cache, "notch:-1");

        assertTrue("get() must refresh writtenAt: was " + before + ", now " + after, after > before);
    }

    @Test
    public void aMissIsNotTimestamped() throws Exception {
        ProtectionCountCache cache = new ProtectionCountCache();

        assertTrue("get() on a miss returns null", cache.get("Notch", -1) == null);
        assertTrue("a miss must not leave an idle timestamp behind",
                timestamp(cache, "notch:-1") == null);
    }

    private static Long timestamp(ProtectionCountCache cache, String key) throws Exception {
        Field field = ProtectionCountCache.class.getDeclaredField("writtenAt");
        field.setAccessible(true);

        Object value = ((Map<?, ?>) field.get(cache)).get(key);

        return value == null ? null : (Long) value;
    }
}
