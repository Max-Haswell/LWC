package com.griefcraft.model;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The metadata array of a history row.
 * <p/>
 * Two defects lived here, both reachable from a plain history row:
 * <ul>
 * <li>{@code removeMetaData()} built its working list with
 * {@code Arrays.asList(metadata)} and then called {@code remove()} on it. That
 * list is fixed-size, so the call threw {@link UnsupportedOperationException}
 * instead of removing anything.</li>
 * <li>{@code addMetaData()} and friends dereferenced the array directly, so a row
 * whose metadata column was NULL (which {@code resolveHistory()} stores as an
 * empty array, but {@code setMetaData(null)} stores as null) threw a
 * NullPointerException.</li>
 * </ul>
 * No database and no server are involved.
 */
public class HistoryMetaDataTest {

    @Test
    public void removeDropsTheEntryAndReportsIt() {
        History history = new History();
        history.addMetaData("creator=Alice");
        history.addMetaData("destroyer=Bob");

        assertTrue("the entry was present, so removal must report success",
                history.removeMetaData("creator=Alice"));
        assertArrayEquals(new String[]{"destroyer=Bob"}, history.getMetaData());
        assertFalse(history.hasKey("creator"));
        assertTrue(history.hasKey("destroyer"));
    }

    @Test
    public void removeOfAMissingEntryIsHarmless() {
        History history = new History();
        history.addMetaData("creator=Alice");

        // Arrays.asList().remove() used to throw here whatever the value was
        assertFalse(history.removeMetaData("destroyer=Bob"));
        assertEquals(1, history.getMetaData().length);
    }

    @Test
    public void nullMetadataIsTreatedAsEmpty() {
        History history = new History();
        history.setMetaData(null);

        // a row read without a metadata column
        assertEquals(0, history.getMetaData().length);
        assertFalse(history.hasKey("creator"));
        assertEquals("", history.getString("creator"));
        assertEquals(0, history.getInteger("charge"));

        history.addMetaData("creator=Alice");
        assertEquals("Alice", history.getString("creator"));
    }

    @Test
    public void removeWorksOnANullMetadataRow() {
        History history = new History();
        history.setMetaData(null);

        assertFalse(history.removeMetaData("creator=Alice"));
        assertEquals(0, history.getMetaData().length);
    }

    @Test
    public void nullEntriesDoNotBreakTheLookup() {
        History history = new History();
        history.setMetaData(new String[]{null, "creator=Alice"});

        // a hand-edited metadata column can contain an empty entry
        assertTrue(history.hasKey("creator"));
        assertEquals("Alice", history.getString("creator"));
    }
}
