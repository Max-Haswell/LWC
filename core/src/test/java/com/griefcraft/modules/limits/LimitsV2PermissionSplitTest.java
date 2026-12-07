package com.griefcraft.modules.limits;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Parsing a per-block limit out of a permission node.
 * <p/>
 * {@code lwc.protect.<block>.<count>} was split with
 * {@code permission.split(".")}. In a regular expression "." matches any
 * character, so the result was one entry per character
 * ("chest.10" became c,h,e,s,t,.,1,0). The following
 * {@code split.length != 2} check therefore rejected every node, and the
 * per-block limits an operator granted through permissions never applied: the
 * player fell back to the default limit.
 * <p/>
 * The parsing rule is reproduced here because it sits behind a live
 * {@code Player} and its permission attachments.
 */
public class LimitsV2PermissionSplitTest {

    private static final String PREFIX = "lwc.protect.";

    /**
     * The old split: "." as a regular expression.
     */
    private static String[] splitOld(String permission) {
        return permission.substring(PREFIX.length()).split(".");
    }

    /**
     * The split as it is written in findLimitsViaPermissions().
     */
    private static String[] split(String permission) {
        return permission.substring(PREFIX.length()).split("\\.");
    }

    @Test
    public void theOldSplitBrokeTheNodeIntoCharacters() {
        // every character matched the separator, so nothing was left at all
        assertEquals(0, splitOld("lwc.protect.chest.10").length);
        assertTrue(splitOld("lwc.protect.chest.10").length != 2);
    }

    @Test
    public void aBlockLimitIsParsed() {
        String[] parts = split("lwc.protect.chest.10");

        assertEquals(2, parts.length);
        assertEquals("chest", parts[0]);
        assertEquals("10", parts[1]);
        assertEquals(10, Integer.parseInt(parts[1]));
    }

    @Test
    public void theWildcardLimitIsParsed() {
        String[] parts = split("lwc.protect.*.5");

        assertEquals(2, parts.length);
        assertEquals("*", parts[0]);
        assertEquals(5, Integer.parseInt(parts[1]));
    }

    @Test
    public void aNodeWithMoreSegmentsIsStillRejected() {
        // "lwc.protect.chest.10.extra" is not a limit
        assertTrue(split("lwc.protect.chest.10.extra").length != 2);
    }
}
