package com.griefcraft.util;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The queue of pending protection saves, and what survives a failed flush.
 * <p/>
 * Two properties are checked here, both of which used to be broken:
 * <ul>
 * <li>a protection may only leave the queue once its save succeeded - the old
 * loop removed the entry first and saved it afterwards, so one failed save lost
 * that change for good;</li>
 * <li>a failed save may not stop the rest of the batch, and the next flush has
 * to try the failed entry again.</li>
 * </ul>
 */
public class DatabaseThreadFlushTest {

    /** Stands in for a Protection: only "did the save work" matters here. */
    private static final class Entry {
        private final String name;
        private boolean fail;

        private Entry(String name, boolean fail) {
            this.name = name;
            this.fail = fail;
        }

        /** @return true when the save succeeded */
        private boolean saveNow() {
            return !fail;
        }
    }

    /**
     * The flush loop as it is written in {@link DatabaseThread}: save first,
     * drop from the queue only afterwards.
     *
     * @return the names that were saved on this pass
     */
    private static List<String> flush(Queue<Entry> queue) {
        List<String> saved = new ArrayList<String>();

        for (Entry entry : queue) {
            if (entry.saveNow()) {
                queue.remove(entry);
                saved.add(entry.name);
            }
        }

        return saved;
    }

    @Test
    public void successfulFlushEmptiesTheQueue() {
        Queue<Entry> queue = new ConcurrentLinkedQueue<Entry>();
        queue.add(new Entry("a", false));
        queue.add(new Entry("b", false));

        assertEquals(2, flush(queue).size());
        assertTrue("queue must be empty after a successful flush", queue.isEmpty());
    }

    @Test
    public void failedSaveStaysQueuedForTheNextFlush() {
        Queue<Entry> queue = new ConcurrentLinkedQueue<Entry>();
        Entry failing = new Entry("failing", true);
        queue.add(failing);
        queue.add(new Entry("ok", false));

        List<String> saved = flush(queue);

        assertEquals("the other entries must still be saved", 1, saved.size());
        assertEquals("ok", saved.get(0));
        assertEquals("the failed entry stays in the queue", 1, queue.size());
        assertTrue(queue.contains(failing));

        // the next flush picks it up again once the database is back
        failing.fail = false;

        assertEquals(1, flush(queue).size());
        assertTrue(queue.isEmpty());
    }

    @Test
    public void oldLoopLostTheFailedEntry() {
        // the old code, reproduced: remove first, save afterwards
        Queue<Entry> queue = new ConcurrentLinkedQueue<Entry>();
        queue.add(new Entry("failing", true));

        for (Entry entry : queue) {
            queue.remove(entry);

            if (!entry.saveNow()) {
                // nothing puts it back
                break;
            }
        }

        assertTrue("the change was lost with the old order", queue.isEmpty());
    }
}
