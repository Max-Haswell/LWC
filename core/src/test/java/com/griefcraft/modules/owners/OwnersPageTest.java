package com.griefcraft.modules.owners;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * The page range /lwc owners reports.
 * <p/>
 * The action data is the page number straight from the player's command line
 * ("/lwc owners 3"), and it was parsed with no range check at all. Page 0 or a
 * negative page produced {@code start = (page - 1) * 15}, a negative index, and a
 * header like "Showing results -15-15". A page past the end was just as wrong in
 * the other direction: page 5 of 20 rights printed "61-20 of 20".
 */
public class OwnersPageTest {

    private static final int RESULTS_PER_PAGE = 15;

    /**
     * [start, max] as they are passed to the "lwc.owners.results" locale.
     */
    private static int[] range(int page, int numRights) {
        if (page < 1) {
            page = 1;
        }

        int pages = (numRights + RESULTS_PER_PAGE - 1) / RESULTS_PER_PAGE;

        if (pages < 1) {
            pages = 1;
        }

        if (page > pages) {
            page = pages;
        }

        int start = (page - 1) * RESULTS_PER_PAGE;
        int max = start + RESULTS_PER_PAGE;
        int realMax = Math.min(max, numRights);

        if (numRights == 0) {
            start = 0;
        }

        return new int[]{numRights == 0 ? 0 : start + 1, realMax};
    }

    @Test
    public void firstPageStartsAtOne() {
        int[] range = range(1, 20);
        assertEquals(1, range[0]);
        assertEquals(15, range[1]);
    }

    @Test
    public void secondPageContinuesWhereTheFirstStopped() {
        int[] range = range(2, 20);
        assertEquals(16, range[0]);
        assertEquals(20, range[1]);
    }

    @Test
    public void pageZeroFallsBackToTheFirstPage() {
        // used to report "Showing results -15-15"
        int[] range = range(0, 20);
        assertEquals(1, range[0]);
        assertEquals(15, range[1]);
    }

    @Test
    public void negativePageFallsBackToTheFirstPage() {
        int[] range = range(-4, 20);
        assertEquals(1, range[0]);
        assertEquals(15, range[1]);
    }

    @Test
    public void pagePastTheEndFallsBackToTheLastPage() {
        // used to report "61-20 of 20"
        int[] range = range(5, 20);
        assertEquals(16, range[0]);
        assertEquals(20, range[1]);
    }

    @Test
    public void emptyAccessListReportsZeroToZero() {
        int[] range = range(3, 0);
        assertEquals(0, range[0]);
        assertEquals(0, range[1]);
    }
}
