package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/**
 * Guards on the string helpers used by the command and access paths.
 * <p/>
 * All of them are reached with values that come straight out of chat, a
 * configuration file or a database row, so a null must be answered instead of
 * thrown: a null here used to surface as an exception from a command or from an
 * access check rather than as "nothing to do".
 */
public class StringUtilNullTest {

    @Test
    public void capitalizeHandlesNull() {
        // Flag.toString() and Permission.toString() go through this
        assertEquals("", StringUtil.capitalizeFirstLetter(null));
        assertEquals("Private", StringUtil.capitalizeFirstLetter("private"));

        // every word is capitalised, which is what the config keys rely on
        assertEquals("Group Entry", StringUtil.capitalizeFirstLetter("group entry"));
    }

    @Test
    public void transformHandlesNull() {
        // "/cpassword" with no password reached this with a null
        assertEquals("", StringUtil.transform(null, '*'));
        assertEquals("****", StringUtil.transform("pass", '*'));
    }

    @Test
    public void commandFlagHandlesNull() {
        // every command module calls hasFlag() with the parsed argument
        assertFalse(StringUtil.hasFlag((String) null, "admin"));
    }

    @Test
    public void fastReplaceHandlesNullNeedle() {
        assertEquals("value", StringUtil.fastReplace("value", null, "x"));
        assertEquals("vxlue", StringUtil.fastReplace("value", "a", "x"));
    }
}
