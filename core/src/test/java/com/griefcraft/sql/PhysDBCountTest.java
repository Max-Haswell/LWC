package com.griefcraft.sql;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Reading a {@code COUNT(*)} that did not come back.
 * <p/>
 * {@code fetch()} reports a failed query and returns null. The counting methods
 * chained {@code .toString()} straight onto that result, so on a database that
 * could not answer, asking for the protection count threw a
 * NullPointerException instead of returning "no idea". Every caller of
 * {@code getProtectionCount()} treats the result as a plain number.
 */
public class PhysDBCountTest {

    /**
     * The conversion as it is written in PhysDB.decodeCount(), without a
     * database behind it.
     */
    private static int decodeCount(Object value) {
        if (value == null) {
            return 0;
        }

        try {
            return Integer.decode(value.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Test
    public void nullCountIsZero() {
        assertEquals(0, decodeCount(null));
    }

    @Test
    public void realCountIsReturned() {
        assertEquals(42, decodeCount(42));
        assertEquals(42, decodeCount("42"));
        assertEquals(0, decodeCount(0));
    }

    @Test
    public void garbageCountIsZeroNotAnException() {
        // some drivers hand back a string with a stray space or a label
        assertEquals(0, decodeCount(""));
        assertEquals(0, decodeCount("not a number"));
        assertEquals(0, decodeCount(" 12x"));
    }

    @Test
    public void oldCodeThrewOnNull() {
        boolean threw = false;

        try {
            // the defect, reproduced: fetch() returned null after reporting the
            // error, and the caller called toString() on it
            Object fetched = null;
            Integer.decode(fetched.toString());
        } catch (NullPointerException e) {
            threw = true;
        }

        assertEquals("the old chain threw on a failed count", true, threw);
        assertEquals("the new helper returns 0", 0, decodeCount(null));
    }
}
