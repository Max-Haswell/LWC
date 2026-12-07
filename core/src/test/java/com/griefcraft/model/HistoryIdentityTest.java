package com.griefcraft.model;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Identity of a history row, and the difference between "loaded" and "changed".
 * <p/>
 * {@code Protection.historyCache} is a {@code HashSet<History>} and History had
 * no {@code equals()}/{@code hashCode()}: the same database row read twice (once
 * as the object attached to a protection, once by {@code loadHistory()}) was
 * stored as two entries. And {@code resolveHistory()} filled the object through
 * the regular setters, every one of which sets {@code modified = true} - so a
 * row that was only <i>read</i> counted as changed and was written straight back
 * by {@code checkAndSaveHistory()}.
 * <p/>
 * No database and no server are involved; the objects are built by hand.
 */
public class HistoryIdentityTest {

    private static History history(int id) {
        History history = new History();
        history.setId(id);

        return history;
    }

    @Test
    public void sameRowIsOneEntryInTheCache() {
        History first = history(42);
        History second = history(42);
        Set<History> cache = new HashSet<History>();

        cache.add(first);
        cache.add(second);

        assertEquals(1, cache.size());
    }

    @Test
    public void differentRowsStayDifferent() {
        Set<History> cache = new HashSet<History>();

        cache.add(history(1));
        cache.add(history(2));

        assertEquals(2, cache.size());
    }

    @Test
    public void unsavedRowsAreNotMerged() {
        // two new history objects have id 0; they are separate transactions and
        // must not collapse into one
        History first = new History();
        History second = new History();

        assertFalse(first.equals(second));
        assertTrue(first.equals(first));
    }

    @Test
    public void nullAndForeignObjectsAreNotEqual() {
        History history = history(7);

        assertFalse(history.equals(null));
        assertFalse(history.equals("7"));
    }

    /**
     * resolveHistory() ends with markClean(): a row that was read from the
     * database is not a pending change.
     */
    @Test
    public void loadedRowIsNotPendingAChange() {
        History history = new History();
        history.setId(9);
        history.setPlayer("Notch");
        history.setTimestamp(1234L);

        // the setters mark it, exactly like resolveHistory() does mid-way
        assertTrue(history.wasModified());

        history.markClean();

        assertFalse(history.wasModified());
    }
}
