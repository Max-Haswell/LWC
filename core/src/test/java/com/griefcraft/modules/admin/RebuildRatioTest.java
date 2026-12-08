package com.griefcraft.modules.admin;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The conversion ratio printed at the end of <code>/lwc admin rebuild</code>.
 * <p/>
 * It was computed as <code>(float) created / (created + failed)</code> with no
 * guard, so a rebuild that found nothing to do divided by zero: the command
 * ended with "NaN% conversion ratio". A rebuild against an empty (fresh) history
 * is exactly that case, and it is the first thing an admin sees after the
 * command reports "Loaded 0 history objects".
 * <p/>
 * The ratio is a plain arithmetic helper, so it is checked without a server.
 */
public class RebuildRatioTest {

    @Test
    public void nothingToDoIsZeroNotNaN() {
        float ratio = AdminRebuild.conversionRatio(0, 0);

        assertFalse("a rebuild with an empty history reported NaN", Float.isNaN(ratio));
        assertEquals(0.0f, ratio, 0.0001f);
    }

    @Test
    public void everythingConvertedIsAHundredPercent() {
        assertEquals(100.0f, AdminRebuild.conversionRatio(7, 0), 0.0001f);
    }

    @Test
    public void everythingFailedIsZeroPercent() {
        assertEquals(0.0f, AdminRebuild.conversionRatio(0, 4), 0.0001f);
    }

    @Test
    public void theRatioCountsBothOutcomes() {
        // 3 of 4, not 3 of 3: failures are part of the total
        assertEquals(75.0f, AdminRebuild.conversionRatio(3, 1), 0.0001f);
    }

    @Test
    public void theRatioIsNeverInfinite() {
        assertTrue(Float.isFinite(AdminRebuild.conversionRatio(0, 0)));
        assertTrue(Float.isFinite(AdminRebuild.conversionRatio(Integer.MAX_VALUE, Integer.MAX_VALUE)));
    }
}
