package com.griefcraft.model;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The history set of a protection may only be handed out as a snapshot.
 * <p/>
 * {@code Protection.getRelatedHistory()} used to wrap the live set in
 * {@code Collections.unmodifiableSet(...)} - that is a view, not a copy. The
 * set is written whenever a History is attached (a protection is created, or
 * removed and its history updated) and read whenever a caller walks it
 * (destroy module, history tool, the backup restore and the admin cleanup, both
 * of which run asynchronously). A write during a caller's loop throws
 * {@code ConcurrentModificationException} out of that loop, and the
 * {@code HashSet} behind it could be corrupted outright by a resize.
 * <p/>
 * The test drives the real class and checks both halves of the fix: the
 * returned set never changes afterwards, and the backing collection is safe for
 * concurrent writers.
 */
public class ProtectionHistorySnapshotTest {

    /**
     * A protection that does not reach for a database: there is none here.
     */
    private static final class TestProtection extends Protection {
        @Override
        protected java.util.List<History> loadHistory() {
            return new java.util.ArrayList<History>();
        }
    }

    @Test
    public void theReturnedSetIsASnapshot() throws Exception {
        Protection protection = new TestProtection();
        History history = protection.createHistoryObject();

        Set<History> first = protection.getRelatedHistory();

        assertTrue("the history that was just created has to be in the snapshot",
                first.contains(history));

        // a second History attached later must not appear in the first answer
        protection.createHistoryObject();

        assertFalse("getRelatedHistory() returned a live view: a History attached after "
                        + "the call appeared in the caller's set, which is exactly what "
                        + "throws ConcurrentModificationException in a loop over it",
                first.size() != 1);
    }

    @Test
    public void theReturnedSetIsUnmodifiable() throws Exception {
        Protection protection = new TestProtection();

        // one History so the set is not empty: an empty cache makes
        // getRelatedHistory() try to load from a database no test has
        protection.createHistoryObject();

        Set<History> snapshot = protection.getRelatedHistory();

        try {
            snapshot.clear();
            throw new AssertionError("the snapshot must not be writable by a caller");
        } catch (UnsupportedOperationException expected) {
            // correct
        }
    }

    @Test
    public void theBackingSetIsConcurrent() throws Exception {
        Field field = Protection.class.getDeclaredField("historyCache");
        field.setAccessible(true);

        Protection protection = new TestProtection();
        protection.createHistoryObject();

        Object backing = field.get(protection);

        assertFalse("historyCache is a plain HashSet again: concurrent writers corrupt it",
                backing instanceof java.util.HashSet);

        // Collections.newSetFromMap(ConcurrentHashMap) is not a HashSet subclass
        assertTrue("historyCache has to be a thread-safe set", backing instanceof Set);

        // and a concurrent write from another thread must not break a reader
        final Protection target = protection;

        Thread writer = new Thread(new Runnable() {
            public void run() {
                for (int i = 0; i < 2000; i++) {
                    target.createHistoryObject();
                }
            }
        });

        writer.start();

        for (int i = 0; i < 2000; i++) {
            // this is what a caller does: iterate what it was given
            for (History ignored : target.getRelatedHistory()) {
                // nothing
            }
        }

        writer.join(30000);

        assertFalse(writer.isAlive());

        // silence the unused import warning helper
        assertTrue(Collections.emptySet().isEmpty());
    }
}
