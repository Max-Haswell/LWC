package com.griefcraft.cache;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The method counters behind {@code /lwc admin report}.
 * <p/>
 * Every cache lookup bumps one of these, and the cache is read and written by
 * the main thread, the flush thread and the async admin tasks. The counter was
 * a plain {@link java.util.HashMap} with a non-atomic
 * {@code get()}+{@code put()}: two threads that read the same value both wrote
 * {@code value + 1}, so increments were lost, and a report that ran while a
 * counter was written could throw
 * {@code ConcurrentModificationException} out of {@code sortByValue()}.
 */
public class MethodCounterConcurrencyTest {

    private static final int THREADS = 8;
    private static final int PER_THREAD = 2000;

    @Test
    public void concurrentIncrementsAreNotLost() throws Exception {
        final MethodCounter counter = new MethodCounter();
        final CountDownLatch start = new CountDownLatch(1);
        final List<Throwable> failures = new ArrayList<Throwable>();

        List<Thread> threads = new ArrayList<Thread>();

        for (int i = 0; i < THREADS; i++) {
            Thread thread = new Thread(new Runnable() {
                public void run() {
                    try {
                        start.await();

                        for (int j = 0; j < PER_THREAD; j++) {
                            counter.increment("getProtection");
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
        assertEquals("increments were lost between threads",
                THREADS * PER_THREAD, counter.get("getProtection"));
    }

    @Test
    public void aReportCanBeSortedWhileCountersAreWritten() throws Exception {
        final MethodCounter counter = new MethodCounter();
        final CountDownLatch start = new CountDownLatch(1);
        final List<Throwable> failures = new ArrayList<Throwable>();

        Thread writer = new Thread(new Runnable() {
            public void run() {
                try {
                    start.await();

                    for (int i = 0; i < 20000; i++) {
                        counter.increment("method" + (i % 20));
                    }
                } catch (Throwable e) {
                    synchronized (failures) {
                        failures.add(e);
                    }
                }
            }
        });

        writer.start();
        start.countDown();

        // the report walks the sorted map while the writer is still counting
        for (int i = 0; i < 500; i++) {
            Map<String, Integer> sorted = counter.sortByValue();

            for (Map.Entry<String, Integer> entry : sorted.entrySet()) {
                assertTrue("the sorted map handed out a null count", entry.getValue() != null);
            }
        }

        writer.join();

        assertTrue("the report threw while the counters were written: " + failures, failures.isEmpty());
    }

    @Test
    public void countingAnUnknownMethodAndANullNameIsSafe() {
        MethodCounter counter = new MethodCounter();

        assertEquals(0, counter.get("never-seen"));
        assertEquals(0, counter.get(null));

        counter.increment(null);
        counter.decrement(null);

        assertEquals("a null method name must not create an entry", 0, counter.sortByValue().size());
    }
}
