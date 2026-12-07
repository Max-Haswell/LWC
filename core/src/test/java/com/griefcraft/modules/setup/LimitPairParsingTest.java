package com.griefcraft.modules.setup;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Reading {@code key value} pairs of /lwc setup limits.
 * <p/>
 * The loop went {@code for (index = 2; index < args.length; index += 2)} and
 * guarded {@code index + 1} with {@code (index + 1) > args.length}. That check is
 * off by one in the only case it matters: an odd number of words, e.g.
 * {@code /lwc setup limits Notch stone 5 dirt}. There {@code index + 1 ==
 * args.length} passes the guard, and {@code args[index + 1]} then throws
 * ArrayIndexOutOfBoundsException out of the command: the admin lost the whole
 * command instead of being told what was wrong.
 */
public class LimitPairParsingTest {

    /**
     * The key/value scan as it is written in LimitsSetup.onCommand().
     * Returns the pairs joined as "key=value", or null when the arguments cannot
     * be paired (the command then answers with a message).
     */
    private static String parse(String[] args) {
        StringBuilder result = new StringBuilder();

        for (int index = 2; index < args.length; index += 2) {
            if (index + 1 >= args.length) {
                return null;
            }

            if (result.length() > 0) {
                result.append(' ');
            }

            result.append(args[index]).append('=').append(args[index + 1]);
        }

        return result.toString();
    }

    /** The old guard, kept for the regression check. */
    private static String parseOld(String[] args) {
        StringBuilder result = new StringBuilder();

        for (int index = 2; index < args.length; index += 2) {
            if ((index + 1) > args.length) {
                continue;
            }

            if (result.length() > 0) {
                result.append(' ');
            }

            result.append(args[index]).append('=').append(args[index + 1]);
        }

        return result.toString();
    }

    @Test
    public void pairsAreRead() {
        assertEquals("stone=5 dirt=2", parse(new String[]{"limits", "Notch", "stone", "5", "dirt", "2"}));
    }

    @Test
    public void singlePairIsRead() {
        assertEquals("default=3", parse(new String[]{"limits", "Notch", "default", "3"}));
    }

    @Test
    public void trailingKeyWithoutValueIsRejected() {
        assertNull(parse(new String[]{"limits", "Notch", "stone", "5", "dirt"}));
    }

    @Test
    public void trailingKeyThrowsWithTheOldGuard() {
        // the regression itself: off-by-one in the length check
        boolean thrown = false;

        try {
            parseOld(new String[]{"limits", "Notch", "stone", "5", "dirt"});
        } catch (ArrayIndexOutOfBoundsException e) {
            thrown = true;
        }

        assertEquals(true, thrown);
    }

    @Test
    public void noPairsAtAll() {
        assertEquals("", parse(new String[]{"limits", "Notch"}));
    }
}
