package com.griefcraft.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Metadata is <code>key=value</code> free text in the database, and an admin can
 * edit it by hand. A key with no value ("creator=", "discount=") is shorter than
 * the key prefix itself, so <code>substring(prefix.length())</code> threw
 * {@link StringIndexOutOfBoundsException} - and every reader of the metadata
 * (history display, refunds, discounts) runs inside an interaction handler, so
 * the crash surfaced as "an internal error occurred".
 */
public class HistoryBareKeyTest {

    private static History history(String... metadata) {
        History history = new History();
        history.setMetaData(metadata);

        return history;
    }

    @Test
    public void aBareKeyIsNotABoolean() {
        assertFalse(history("discount=").getBoolean("discount"));
    }

    @Test
    public void aBareKeyIsAnEmptyString() {
        assertEquals("", history("creator=").getString("creator"));
    }

    @Test
    public void aBareKeyIsZero() {
        assertEquals(0, history("charge=").getInteger("charge"));
        assertEquals(0.0, history("charge=").getDouble("charge"), 0.0001);
    }

    @Test
    public void aRealValueStillReads() {
        History history = history("discount=true", "charge=5.5", "creator=Notch");

        assertTrue(history.getBoolean("discount"));
        assertEquals(5.5, history.getDouble("charge"), 0.0001);
        assertEquals("Notch", history.getString("creator"));
    }

    @Test
    public void aMissingKeyAnswersTheDefault() {
        History history = history("creator=Notch");

        assertFalse(history.getBoolean("discount"));
        assertEquals("", history.getString("discount"));
        assertEquals(0, history.getInteger("discount"));
        assertEquals(0.0, history.getDouble("discount"), 0.0001);
    }

    @Test
    public void aProtectionWithNoTypeDoesNotThrow() {
        // the type column is an ordinal that a row from a newer build can
        // outrange; typeToString() is used in every message that names a
        // protection
        Protection protection = new Protection();

        assertNull("the fixture has no type", protection.getType());
        assertEquals("Unknown", protection.typeToString());
    }
}
