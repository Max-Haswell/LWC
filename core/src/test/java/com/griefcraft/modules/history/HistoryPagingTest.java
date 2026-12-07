package com.griefcraft.modules.history;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The page arithmetic of {@code /lwc history}.
 * <p/>
 * Two defects, both taken straight from the command line:
 * <ul>
 * <li>{@code (page - 1) * ITEMS_PER_PAGE} was computed in {@code int}. A page of
 * 0 or a negative page produced a negative SQL offset, and "/lwc history
 * 999999999" overflowed into another negative one, so the rows the player saw
 * had nothing to do with the page they asked for.</li>
 * <li>The page count divided by {@code page * ITEMS_PER_PAGE} - how many rows the
 * requested page starts at - and then counted the remainder up one page at a
 * time. For a large history that loop ran for thousands of rounds per command,
 * and the answer was still the requested page number instead of the number of
 * pages.</li>
 * </ul>
 * The rules are reproduced here because HistoryModule needs a live server.
 */
public class HistoryPagingTest {

    private static final int ITEMS_PER_PAGE = 15;

    /**
     * The offset clamp as it is written in doHistoryCommand().
     *
     * @return the SQL offset, or -1 when the page cannot be shown
     */
    private static int offset(int page) {
        if (page < 1) {
            page = 1;
        }

        long result = (long) (page - 1) * ITEMS_PER_PAGE;

        return result > Integer.MAX_VALUE ? -1 : (int) result;
    }

    /**
     * The old computation, for the regression check.
     */
    private static int offsetOld(int page) {
        return (page - 1) * ITEMS_PER_PAGE;
    }

    /**
     * The page count as it is written in doHistoryCommand().
     */
    private static int pageCount(int historyCount) {
        return historyCount > 0 ? (historyCount + ITEMS_PER_PAGE - 1) / ITEMS_PER_PAGE : 0;
    }

    @Test
    public void pageZeroAndNegativePagesStartAtTheFirstRow() {
        // used to hand a negative offset to LIMIT
        assertEquals(-15, offsetOld(0));
        assertEquals(0, offset(0));
        assertEquals(0, offset(-3));
    }

    @Test
    public void largePagesDoNotOverflowIntoNegativeOffsets() {
        // (200000000 - 1) * 15 overflows int, so the old code handed LIMIT a
        // negative offset; the page is now refused instead
        assertTrue(offsetOld(200000000) < 0);
        assertEquals(-1, offset(200000000));
    }

    @Test
    public void normalPagesAreUnchanged() {
        assertEquals(0, offset(1));
        assertEquals(15, offset(2));
        assertEquals(ITEMS_PER_PAGE * 41, offset(42));
    }

    @Test
    public void pageCountIsTheNumberOfPages() {
        assertEquals(0, pageCount(0));
        assertEquals(1, pageCount(1));
        assertEquals(1, pageCount(ITEMS_PER_PAGE));
        assertEquals(2, pageCount(ITEMS_PER_PAGE + 1));
        assertEquals(7, pageCount(100));
    }

    @Test
    public void pageCountDoesNotDependOnTheRequestedPage() {
        // 300 rows are twenty pages, whatever page the player asked for
        assertEquals(20, pageCount(300));
        assertEquals(7, pageCount(100));
    }
}
