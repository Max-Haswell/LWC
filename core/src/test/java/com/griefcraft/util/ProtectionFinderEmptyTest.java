package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * A finder that has not matched a block yet.
 * <p/>
 * {@code fullMatchBlocks()} is reached from the cache and from the block-place
 * monitor to re-derive the block set of a protection that was already found,
 * and it began with {@code blocks.add(baseBlock)} without a check. On a finder
 * that never matched anything that put a literal {@code null} into the list,
 * and {@link ProtectionFinder#getProtectionMatchers()} then read
 * {@code baseBlock.getType()}. The class is public and a module can build one
 * itself, so this is reachable from outside the plugin.
 */
public class ProtectionFinderEmptyTest {

    @Test
    public void aFinderWithoutABaseBlockMatchesNothing() {
        ProtectionFinder finder = new ProtectionFinder(null);

        assertNull(finder.getBaseBlock());
        assertEquals(0, finder.getProtectionMatchers().length);

        finder.fullMatchBlocks();

        assertTrue("fullMatchBlocks() without a base block added " + finder.getBlocks(),
                finder.getBlocks().isEmpty());
    }
}
