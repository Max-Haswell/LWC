package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Reading the first argument of a command.
 * <p/>
 * {@code /lwc mode} without a mode name produces an empty argument array. Every
 * command module checks the command name first, then reads {@code args[0]}, so
 * the empty array has to be handled by the flag check itself and by the three
 * mode modules that used to index into the array before checking its length.
 */
public class CommandArgumentsTest {

    @Test
    public void emptyArgumentListHasNoFlag() {
        // used to throw ArrayIndexOutOfBoundsException inside the event dispatch
        assertFalse(StringUtil.hasFlag(new String[0], "mode"));
        assertFalse(StringUtil.hasFlag(new String[0], "p"));
    }

    @Test
    public void nullArgumentListHasNoFlag() {
        assertFalse(StringUtil.hasFlag((String[]) null, "mode"));
    }

    @Test
    public void flagMatchesWithAndWithoutTheDash() {
        assertTrue(StringUtil.hasFlag(new String[]{"mode", "persist"}, "mode"));
        assertTrue(StringUtil.hasFlag(new String[]{"-mode"}, "mode"));
        assertFalse(StringUtil.hasFlag(new String[]{"persist"}, "mode"));
    }

    @Test
    public void flagComparisonIgnoresCase() {
        assertTrue(StringUtil.hasFlag(new String[]{"Mode"}, "mode"));
    }
}
