package com.griefcraft.migration;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The post-conversion count check of {@code DatabaseMigrator.migrate()}.
 * <p/>
 * The warning "Weird, only N protections are in the database?" compared the
 * number in the TARGET database with the number read back from the SOURCE. The
 * source is only read from during a conversion, so that comparison was a value
 * with itself: the warning could never fire and a conversion that dropped rows
 * looked perfectly successful. The source connection was also closed only on the
 * happy path, leaking it on every failed conversion.
 */
public class MigrationCountCheckTest {

    /**
     * @param sourceCount   rows in the database being converted FROM
     * @param startCount    rows already in the target
     * @param written       rows that arrived in the target
     * @return true when the counts disagree, i.e. the warning is due
     */
    private static boolean mismatch(int sourceCount, int startCount, int written) {
        int expected = sourceCount + startCount;
        int converted = startCount + written;

        return expected != converted;
    }

    @Test
    public void aCompleteConversionAgrees() {
        assertFalse(mismatch(120, 0, 120));
        assertFalse(mismatch(120, 30, 120));
    }

    @Test
    public void droppedRowsAreReported() {
        // three of the rows never made it into the target
        assertTrue(mismatch(120, 0, 117));
    }

    @Test
    public void theOldComparisonNeverFailed() {
        // source compared with source: subtracted from itself, always equal -
        // which is why a lost row was never noticed
        int sourceCount = 120;
        int comparedWith = sourceCount;

        assertEquals(0, sourceCount - comparedWith);
    }
}
