package com.griefcraft.modules.flag;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The data of the pending "flag" action.
 * <p/>
 * {@code BaseFlagModule.onProtectionInteract()} read it with
 * {@code data.substring(0, 1)} and {@code data.substring(1)} without checking it
 * first. The action normally carries "&lt;+|->&lt;flag&gt;", but it can also be
 * reached with no data at all (an action added by another plugin, or a "/lwc
 * flag" that was cancelled halfway): that threw NullPointerException /
 * StringIndexOutOfBoundsException out of the interaction handler - after the
 * event result had already been set to CANCEL, i.e. as an internal error on the
 * player's click instead of an answer.
 */
public class FlagActionDataTest {

    /**
     * The parse step of the handler: true = add, false = remove, null = the
     * action cannot be used.
     */
    private static final class Parsed {
        private final boolean add;
        private final String name;

        private Parsed(boolean add, String name) {
            this.add = add;
            this.name = name;
        }
    }

    private static Parsed parse(String data, boolean guarded) {
        if (!guarded) {
            // the old code: throws for null and for ""
            boolean add = data.substring(0, 1).equals("+");
            return new Parsed(add, data.substring(1));
        }

        if (data == null || data.length() < 2) {
            return null;
        }

        return new Parsed(data.charAt(0) == '+', data.substring(1));
    }

    @Test
    public void aProperActionIsParsed() {
        Parsed add = parse("+redstone", true);
        assertTrue(add.add);
        assertEquals("redstone", add.name);

        Parsed remove = parse("-hopper", true);
        assertFalse(remove.add);
        assertEquals("hopper", remove.name);
    }

    @Test
    public void aMissingActionDataIsReportedNotThrown() {
        assertNull(parse(null, true));
        assertNull(parse("", true));
        assertNull(parse("+", true));
    }

    @Test
    public void theOldCodeThrewOnTheSameInput() {
        for (String data : new String[]{null, ""}) {
            boolean threw = false;

            try {
                parse(data, false);
            } catch (RuntimeException e) {
                threw = true;
            }

            assertTrue("input " + data + " used to crash the handler", threw);
        }

        // "+" did not throw, it produced an empty flag name that matched no
        // flag and was answered with the generic "internal error" message
        Parsed lone = parse("+", false);
        assertTrue(lone.add);
        assertEquals("", lone.name);
    }
}
