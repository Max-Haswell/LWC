package com.griefcraft.util.matchers;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * The two blocks a door protection covers.
 * <p/>
 * A door is exactly two blocks tall. {@code DoorMatcher.matches()} used to add
 * {@code block.getRelative(BlockFace.DOWN)} as the "other half" in both
 * single-half branches, which is the block <b>below</b> the door - not part of
 * it. The finder's blocks are what {@code ProtectionCache} maps for the
 * protection, so a chest standing under a door became an alias for that door.
 */
public class DoorMatcherHeightsTest {

    @Test
    public void bottomHalfClickedCoversTheTwoDoorBlocks() {
        // door occupies y = 10 and 11, the player clicked the bottom one
        int[] heights = DoorMatcher.doorHeights(10, false);
        assertEquals(10, heights[0]);
        assertEquals(11, heights[1]);
    }

    @Test
    public void topHalfClickedCoversTheSameTwoBlocks() {
        // same door, the player clicked the top one: the pair must not change
        int[] heights = DoorMatcher.doorHeights(11, true);
        assertEquals(10, heights[0]);
        assertEquals(11, heights[1]);
    }

    @Test
    public void theOldCodeReachedOutsideTheDoor() {
        int baseY = 10; // clicked the bottom half

        // the old code added the base block plus the block below the door
        int[] old = {baseY + 1, baseY - 1};
        int[] expected = DoorMatcher.doorHeights(baseY, false);

        // 9 is below the door and does not belong to it
        assertEquals(9, old[1]);
        assertEquals("the block below the door is not part of it", 10, expected[0]);
        assertEquals("the door is two blocks tall", 11, expected[1]);
    }

    @Test
    public void aDoorAtTheTopOfTheWorldDoesNotWrapAround() {
        // y = 255 is the highest block; clicking its top half must still give a
        // valid pair and not 256
        int[] heights = DoorMatcher.doorHeights(255, true);

        assertEquals(254, heights[0]);
        assertEquals(255, heights[1]);
    }
}
