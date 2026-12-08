package com.griefcraft.util;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The query counter behind {@code /lwc admin report}.
 * <p/>
 * Every prepared statement bumps it, and statements are prepared from the main
 * thread, from the flush thread and from the async admin tasks. The counter was
 * a plain {@code static int} bumped with {@code queries++} (read, add, write),
 * so concurrent callers overwrote each other and the report understated the
 * database load - the one number that section exists to show.
 */
public class StatisticsQueryCounterTest {

    private static final int THREADS = 8;
    private static final int PER_THREAD = 5000;

    @Test
    public void theCounterOnlyMovesForward() {
        long before = Statistics.getQueryCount();

        Statistics.addQuery();
        Statistics.addQuery();

        assertEquals(before + 2, Statistics.getQueryCount());
    }

    @Test
    public void concurrentQueriesAreAllCounted() throws Exception {
        long before = Statistics.getQueryCount();

        final CountDownLatch start = new CountDownLatch(1);
        final List<Throwable> failures = new ArrayList<Throwable>();
        List<Thread> threads = new ArrayList<Thread>();

        for (int i = 0; i < THREADS; i++) {
            Thread thread = new Thread(new Runnable() {
                public void run() {
                    try {
                        start.await();

                        for (int j = 0; j < PER_THREAD; j++) {
                            Statistics.addQuery();
                        }
                    } catch (Throwable e) {
                        synchronized (failures) {
                            failures.add(e);
                        }
                    }
                }
            });

            threads.add(thread);
            thread.start();
        }

        start.countDown();

        for (Thread thread : threads) {
            thread.join();
        }

        assertTrue("a counting thread failed: " + failures, failures.isEmpty());
        assertEquals("query counts were lost between threads",
                (long) THREADS * PER_THREAD, Statistics.getQueryCount() - before);
    }
}
