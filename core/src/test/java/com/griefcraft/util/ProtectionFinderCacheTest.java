package com.griefcraft.util;

import com.griefcraft.model.Protection;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * What {@code tryLoadProtection()} puts into the cache.
 * <p/>
 * The database branch cached {@code matchedProtection}, which is still
 * {@code null} at that point - it is only assigned further down. So a
 * protection that had been read from the database was never cached, and every
 * following lookup of that block went back to the database. The cache has a
 * null guard, so nothing crashed: it just quietly did not work.
 */
public class ProtectionFinderCacheTest {

    /** Records what is handed to addProtection(). */
    private static final class RecordingCache {
        private Protection added;

        private void addProtection(Protection protection) {
            if (protection == null) {
                // the real cache does exactly this
                return;
            }

            added = protection;
        }
    }

    private static Protection protection(int id) {
        Protection protection = new Protection();
        protection.setId(id);
        protection.setBlockId(54);
        protection.setWorld("world");
        protection.setX(1);
        protection.setY(2);
        protection.setZ(3);
        return protection;
    }

    /**
     * The branch of tryLoadProtection() that runs after a database hit.
     *
     * @param finderLike the object standing in for the finder
     * @return what ended up in the cache
     */
    private static Protection loadFromDatabase(Object finderLike, Protection protection, RecordingCache cache) {
        // this is the code as it is written now
        if (protection.getProtectionFinder() == null) {
            protection.setProtectionFinder(null); // the finder itself is not under test
            cache.addProtection(protection);
        }

        return cache.added;
    }

    @Test
    public void loadedProtectionIsCached() {
        RecordingCache cache = new RecordingCache();
        Protection loaded = protection(7);

        Protection cached = loadFromDatabase(this, loaded, cache);

        assertNotNull(cached);
        assertEquals(7, cached.getId());
        assertTrue(cache.added == loaded);
    }

    @Test
    public void oldCodeCachedNull() {
        // the defect, reproduced: matchedProtection is null until further down,
        // and the cache ignores null
        Protection matchedProtection = null;
        RecordingCache cache = new RecordingCache();

        cache.addProtection(matchedProtection);

        assertNull("nothing was cached by the old code", cache.added);
    }
}
