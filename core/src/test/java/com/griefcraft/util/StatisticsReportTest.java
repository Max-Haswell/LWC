package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Numbers printed by {@code /lwc admin report}.
 * <p/>
 * Both helpers divided by a value that can legitimately be zero:
 * <ul>
 * <li>the running time is 0 during the first second after
 * {@link Statistics#init()}, which made the report print
 * {@code Infinity / second} (and {@code NaN} for an empty counter);</li>
 * <li>{@code core.cacheSize} can be configured as 0, which made the cache usage
 * print {@code NaN%}.</li>
 * </ul>
 * The helpers are package private precisely so that the arithmetic can be
 * checked without a running server.
 */
public class StatisticsReportTest {

    @Test
    public void aRateOverZeroSecondsDoesNotBecomeInfinity() {
        double average = Statistics.getAverage(42, 0);

        assertEquals(42.0, average, 0.0);
    }

    @Test
    public void aNegativeIntervalIsTreatedLikeZero() {
        // the running time is computed from wall clocks, so a clock that moves
        // backwards must not turn the report into a negative rate either
        assertEquals(7.0, Statistics.getAverage(7, -3), 0.0);
    }

    @Test
    public void aNormalRateIsDividedByTheInterval() {
        assertEquals(10.0, Statistics.getAverage(1200, 120), 0.0001);
    }

    @Test
    public void anEmptyCounterIsZero() {
        assertEquals(0.0, Statistics.getAverage(0, 0), 0.0);
        assertEquals(0.0, Statistics.getAverage(0, 30), 0.0);
    }

    @Test
    public void cacheUsageOfAZeroCapacityIsZero() {
        assertEquals(0.0, Statistics.cachePercentFilled(0, 0), 0.0);
        assertEquals(0.0, Statistics.cachePercentFilled(5, 0), 0.0);
    }

    @Test
    public void cacheUsageIsAPercentage() {
        assertEquals(50.0, Statistics.cachePercentFilled(500, 1000), 0.0001);
        assertEquals(100.0, Statistics.cachePercentFilled(1000, 1000), 0.0001);
    }
}
