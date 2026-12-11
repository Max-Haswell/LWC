package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Points in time versus lengths of time.
 * <p/>
 * {@code timeToString(long)} took an epoch timestamp, but every caller that had
 * a <i>duration</i> handed it one - {@code Protection.toString()} ("Last
 * accessed"), both lines of the history details, and the running time in
 * {@code /lwc admin report}. The duration was then divided down as if it were a
 * timestamp, so two years of idleness was printed as "729 days" and the uptime
 * of a two-day-old server as "2 days" only by accident.
 */
public class TimeUtilTest {

    private static long now() {
        return System.currentTimeMillis() / 1000L;
    }

    @Test
    public void aDurationUsesTheUnitsItWasWrittenIn() {
        // the units of parseTime(), so the two directions agree
        assertEquals("2 years 1 month 3 days", TimeUtil.durationToString(
                2 * 31556926L + 2629743L + 3 * 86400L));
        // two weeks of the same length parseTime() uses for "2 weeks"
        assertEquals("14 days", TimeUtil.durationToString(2 * 604800L));
    }

    @Test
    public void singularUnitsHaveNoPlural() {
        assertEquals("1 hour", TimeUtil.durationToString(3600L));
        assertEquals("less than a second", TimeUtil.durationToString(0L));
    }

    @Test
    public void aTimestampBecomesTheTimeSinceThen() {
        // (startsWith: the two now() calls may fall into different seconds)
        assertTrue(TimeUtil.timeToString(now() - 2 * 31556926L).startsWith("2 years"));
        // a timestamp in the future (clock skew, a hand-edited row) is not "ago"
        assertEquals("Not yet known", TimeUtil.timeToString(now() + 3600L));
    }

    @Test
    public void anOldTimestampIsNotScrunchedIntoDays() {
        // the defect: two years went through timeToString() and came back as
        // "729 days", because it subtracted the duration a second time
        String twoYears = TimeUtil.timeToString(now() - 2 * 31556926L);

        assertTrue(twoYears.contains("year"));
    }
}
