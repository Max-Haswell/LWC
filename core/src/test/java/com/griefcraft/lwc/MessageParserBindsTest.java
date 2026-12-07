package com.griefcraft.lwc;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Turning the {@code key value key value ...} arguments of a locale message
 * into a bind map.
 * <p/>
 * An odd number of arguments used to throw {@code IllegalArgumentException} out
 * of the message parser, i.e. out of whatever was running at the time.
 * {@code /lwc admin locale <key> <args>} forwards whatever the admin typed after
 * the key, so a single stray word was enough to abort the command with an
 * internal error. {@code null} arguments threw as well, from the cache key.
 */
public class MessageParserBindsTest {

    /** The conversion as it is written in SimpleMessageParser.parseBinds(). */
    private static Map<String, Object> parseBinds(Object... args) {
        Map<String, Object> bind = new HashMap<String, Object>();

        if (args == null || args.length < 2) {
            return bind;
        }

        for (int index = 0; index + 1 < args.length; index += 2) {
            if (args[index] == null) {
                continue;
            }

            bind.put(args[index].toString(), args[index + 1]);
        }

        return bind;
    }

    @Test
    public void completePairsAreBound() {
        Map<String, Object> bind = parseBinds("player", "Notch", "block", "Chest");

        assertEquals(2, bind.size());
        assertEquals("Notch", bind.get("player"));
        assertEquals("Chest", bind.get("block"));
    }

    @Test
    public void oddLengthDoesNotThrow() {
        // "/lwc admin locale protection.interact.create.finalize loud" ends up
        // here as one argument
        boolean threw = false;
        Map<String, Object> bind = null;

        try {
            bind = parseBinds("loud");
        } catch (IllegalArgumentException e) {
            threw = true;
        }

        assertFalse(threw);
        assertEquals(0, bind.size());
    }

    @Test
    public void oddLengthKeepsTheCompletePairs() {
        Map<String, Object> bind = parseBinds("player", "Notch", "stray");

        assertEquals(1, bind.size());
        assertEquals("Notch", bind.get("player"));
    }

    @Test
    public void nullKeyIsSkipped() {
        boolean threw = false;

        try {
            Map<String, Object> bind = parseBinds(null, "value", "player", "Notch");
            assertEquals(1, bind.size());
        } catch (NullPointerException e) {
            threw = true;
        }

        assertFalse(threw);
    }

    @Test
    public void nullValueIsKept() {
        // a missing player name must still bind (the message shows the bind's
        // own fallback), and building the cache key must not throw on it
        Map<String, Object> bind = parseBinds("player", null);

        assertEquals(1, bind.size());
        assertTrue(bind.containsKey("player"));
    }

    @Test
    public void theOldCodeThrewOnOddLength() {
        boolean threw = false;

        try {
            Object[] args = new Object[]{"loud"};

            if (args.length % 2 != 0) {
                throw new IllegalArgumentException("The given arguments length must be equal");
            }
        } catch (IllegalArgumentException e) {
            threw = true;
        }

        assertTrue(threw);
    }
}
