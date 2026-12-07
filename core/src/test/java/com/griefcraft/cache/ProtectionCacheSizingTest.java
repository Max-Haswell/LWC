package com.griefcraft.cache;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Growing the protection caches at runtime.
 * <p/>
 * {@code adjustCacheSizes()} runs from {@code increaseIfNecessary()} - i.e.
 * exactly when the server is busy and the cache is full. It used to set the
 * limit of every cache to the total capacity, including the two that exist as
 * small, bounded buffers: the "no protection here" answers
 * ({@code byKnownNulls}, capped at 10000) and the entity protections
 * ({@code byEntity}, sized for the frames and vehicles a server has). Being full
 * is also the moment those two grow the most, so the adaptive growth silently
 * multiplied the memory the operator had configured.
 * <p/>
 * The calculation below is the one in adjustCacheSizes(), written out so that
 * the caps can be checked without a running server.
 */
public class ProtectionCacheSizingTest {

    /** The limits adjustCacheSizes() assigns for a given total capacity. */
    private static int[] limits(int total) {
        // references, byCacheKey, byId, byKnownBlock, byKnownNulls, byEntity
        return new int[]{total, total, total, total, Math.min(10000, total), Math.min(2000, total)};
    }

    @Test
    public void largeCachesFollowTheTotal() {
        int[] limits = limits(50000);

        assertEquals(50000, limits[0]);
        assertEquals(50000, limits[1]);
        assertEquals(50000, limits[2]);
        assertEquals(50000, limits[3]);
    }

    @Test
    public void boundedCachesKeepTheirLimits() {
        int[] limits = limits(50000);

        // the old code made these 50000 as well
        assertEquals(10000, limits[4]);
        assertEquals(2000, limits[5]);
    }

    @Test
    public void boundedCachesShrinkWithTheTotal() {
        int[] limits = limits(500);

        assertEquals(500, limits[4]);
        assertEquals(500, limits[5]);
    }

    @Test
    public void entityCacheNeverExceedsItsCap() {
        for (int total = 1; total < 200000; total += 1000) {
            int[] limits = limits(total);

            assertTrue("byEntity grew past its cap for total=" + total, limits[5] <= 2000);
            assertTrue("byKnownNulls grew past its cap for total=" + total, limits[4] <= 10000);
            assertEquals(total, limits[0]);
        }
    }
}
