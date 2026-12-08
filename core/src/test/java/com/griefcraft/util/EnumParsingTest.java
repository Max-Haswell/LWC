package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Converting configuration text to an enum constant.
 * <p/>
 * The plugin used {@code Enum.valueOf()} on values that come out of core.yml,
 * iconomy.yml and permission nodes. That throws IllegalArgumentException - which
 * none of the surrounding "expected a number" handlers catch - so one mistyped
 * (or missing) word reached the protection registration handler and came back to
 * the player as "an internal error occurred", with the protection not created.
 */
public class EnumParsingTest {

    private enum Mode {
        TOTAL, EXACT, IN_USE
    }

    @Test
    public void aKnownValueMatches() {
        assertEquals(Mode.EXACT, StringUtil.parseEnum(Mode.class, "EXACT"));
    }

    @Test
    public void caseAndPaddingAreIgnored() {
        assertEquals(Mode.IN_USE, StringUtil.parseEnum(Mode.class, "  in_use "));
        assertEquals(Mode.TOTAL, StringUtil.parseEnum(Mode.class, "total"));
    }

    @Test
    public void anUnknownValueIsNotAnException() {
        // valueOf() threw IllegalArgumentException here
        assertNull(StringUtil.parseEnum(Mode.class, "free"));

        boolean threw = false;

        try {
            Mode.valueOf("free");
        } catch (IllegalArgumentException e) {
            threw = true;
        }

        assertTrue("the old call is the crash this replaces", threw);
    }

    @Test
    public void emptyAndNullDoNotThrow() {
        // valueOf(null) threw NullPointerException, and "" threw as well
        assertNull(StringUtil.parseEnum(Mode.class, null));
        assertNull(StringUtil.parseEnum(Mode.class, ""));
        assertNull(StringUtil.parseEnum(Mode.class, "   "));
    }
}
