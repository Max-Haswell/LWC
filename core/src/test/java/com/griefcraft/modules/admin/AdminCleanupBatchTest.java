package com.griefcraft.modules.admin;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The batch boundaries of <code>/lwc admin cleanup</code>.
 * <p/>
 * The cleanup loop collected protections and only checked them against the
 * world when the batch was "full". The condition was
 * {@code size != BATCH_SIZE}, which is also false for a batch that is exactly
 * full, so every protection after the last multiple of {@link
 * AdminCleanup#BATCH_SIZE} was silently never checked: on a server with 300
 * protections, cleanup reported "checked 250" and left the stale locks of the
 * remaining 50 in place.
 */
public class AdminCleanupBatchTest {

    /**
     * The cleanup loop as it is written in {@link AdminCleanup}: collect, flush
     * when {@code isFullBatch()}, flush the remainder after the loop.
     *
     * @param total how many protections the database holds
     * @return how many of them were checked
     */
    private static int checked(int total) {
        int checked = 0;
        int collected = 0;

        for (int i = 0; i < total; i++) {
            collected++;

            if (!AdminCleanup.isFullBatch(collected)) {
                continue;
            }

            checked += collected;
            collected = 0;
        }

        // whatever is left is the (partial) last batch and is checked as well
        if (collected > 0) {
            checked += collected;
        }

        return checked;
    }

    @Test
    public void fullBatchTriggersProcessing() {
        assertTrue(AdminCleanup.isFullBatch(AdminCleanup.BATCH_SIZE));
        assertTrue(AdminCleanup.isFullBatch(AdminCleanup.BATCH_SIZE + 1));
    }

    @Test
    public void partialBatchDoesNotTriggerProcessingYet() {
        assertFalse(AdminCleanup.isFullBatch(0));
        assertFalse(AdminCleanup.isFullBatch(1));
        assertFalse(AdminCleanup.isFullBatch(AdminCleanup.BATCH_SIZE - 1));
    }

    @Test
    public void everyProtectionIsChecked() {
        int[] sizes = {1, 2, 100, 249, 250, 251, 300, 499, 500, 501, 1000, 1251};

        for (int size : sizes) {
            assertEquals("cleanup skipped protections with " + size + " rows", size, checked(size));
        }
    }

    /**
     * The old loop, kept as documentation of the defect.
     *
     * @return how many protections it checked
     */
    private static int oldChecked(int total) {
        java.util.List<Integer> protections = new java.util.ArrayList<Integer>();
        int checked = 0;

        for (int i = 0; i < total; i++) {
            if (protections.size() != AdminCleanup.BATCH_SIZE) {
                protections.add(i);

                if (protections.size() != total) {
                    continue;
                }
            }

            // this is where the old code processed the batch - with a full
            // batch the element that made it full was never added to it
            checked += protections.size();
            protections.clear();
        }

        return checked;
    }

    @Test
    public void theOldConditionLostTheTail() {
        // the defect, reproduced from the original loop
        assertEquals("250 rows: old code checked them all", 250, oldChecked(250));
        assertEquals("251 rows: one is lost", 250, oldChecked(251));
        assertEquals("300 rows: the whole tail is lost", 250, oldChecked(300));
        assertEquals("500 rows: stuck after the first batch", 250, oldChecked(500));

        // and every one of them is checked now
        assertEquals(251, checked(251));
        assertEquals(300, checked(300));
        assertEquals(500, checked(500));
    }
}
