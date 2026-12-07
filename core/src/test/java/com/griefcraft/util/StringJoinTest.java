package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * {@code StringUtil.join()} with an offset taken from command parsing.
 * <p/>
 * Every caller passes an index it has already range-checked, so an offset that
 * is out of range is a caller bug - but it may not silently produce a different
 * string or throw. The old body looped {@code for (i = offset; i < length; i++)}:
 * an offset past the end returned "", which looks like "no arguments", and a
 * negative one threw ArrayIndexOutOfBoundsException out of the command.
 */
public class StringJoinTest {

    private static final String[] ARGS = new String[]{"admin", "locale", "key"};

    @Test
    public void joinsFromTheOffset() {
        assertEquals("locale key", StringUtil.join(ARGS, 1));
        assertEquals("key", StringUtil.join(ARGS, 2));
    }

    @Test
    public void offsetAtTheEndIsEmpty() {
        assertEquals("", StringUtil.join(ARGS, ARGS.length));
    }

    @Test
    public void offsetPastTheEndIsEmpty() {
        assertEquals("", StringUtil.join(ARGS, 99));
    }

    @Test
    public void negativeOffsetStartsAtZero() {
        // used to throw ArrayIndexOutOfBoundsException
        assertEquals("admin locale key", StringUtil.join(ARGS, -1));
    }

    @Test
    public void nullAndEmptyArraysAreEmpty() {
        assertEquals("", StringUtil.join((String[]) null, 0));
        assertEquals("", StringUtil.join(new String[0], 0));
        assertEquals("", StringUtil.join(new String[]{}, 3));
    }
}
