package com.griefcraft.util.matchers;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Which block a wall sign, lever, button or trap door is attached to.
 * <p/>
 * {@code WallMatcher.tryMatchBlock()} tested the raw data value with bit masks.
 * A wall sign's data value is not a bit field - it is one of 2, 3, 4 or 5 - so
 * {@code (data & 0x04) == 0x04} was true for both 4 (west) and 5 (east). A sign
 * with data 5 was therefore reported as attached to the block on its west side
 * as well, and since {@code matches()} returns on the first hit a protection
 * lookup could resolve (and then cache) the wrong block.
 * <p/>
 * The rule is exercised through {@code matchesAttachment()}, which needs no
 * server.
 */
public class WallMatcherAttachmentTest {

    /** Wall sign data values, as Minecraft writes them. */
    private static final byte SIGN_EAST = 5;
    private static final byte SIGN_WEST = 4;
    private static final byte SIGN_SOUTH = 3;
    private static final byte SIGN_NORTH = 2;

    /**
     * The old rule for wall signs, for the regression check.
     */
    private static boolean oldMatch(byte direction, BlockFace face) {
        byte EAST = 0x05;
        byte WEST = 0x04;
        byte SOUTH = 0x03;
        byte NORTH = 0x02;

        return (face == BlockFace.EAST && (direction & EAST) == EAST)
                || (face == BlockFace.WEST && (direction & WEST) == WEST)
                || (face == BlockFace.SOUTH && (direction & SOUTH) == SOUTH)
                || (face == BlockFace.NORTH && (direction & NORTH) == NORTH);
    }

    @Test
    public void aSignFacingEastIsNotAttachedToTheBlockWestOfIt() {
        // the old bit test matched both sides: (5 & 0x04) == 0x04
        assertTrue("the old rule was ambiguous", oldMatch(SIGN_EAST, BlockFace.WEST));

        assertTrue(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_EAST, BlockFace.EAST));
        assertFalse(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_EAST, BlockFace.WEST));
        assertFalse(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_EAST, BlockFace.NORTH));
        assertFalse(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_EAST, BlockFace.SOUTH));
    }

    @Test
    public void aSignFacingWestIsAttachedToTheBlockWestOfIt() {
        assertTrue(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_WEST, BlockFace.WEST));
        assertFalse(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_WEST, BlockFace.EAST));

        // 4 and 5 were indistinguishable to the old bit test: a west sign was
        // matched on the west face, but so was an east sign (5 & 0x04 == 0x04)
        assertFalse(oldMatch(SIGN_WEST, BlockFace.EAST));
        assertTrue(oldMatch(SIGN_EAST, BlockFace.WEST));
    }

    @Test
    public void northAndSouthSignsAreStillMatched() {
        assertTrue(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_NORTH, BlockFace.NORTH));
        assertTrue(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_SOUTH, BlockFace.SOUTH));
        assertFalse(WallMatcher.matchesAttachment(Material.WALL_SIGN, SIGN_NORTH, BlockFace.EAST));
    }

    @Test
    public void anOpenTrapDoorIsStillMatchedToItsWall() {
        // trap door data: direction in the two lowest bits, open state 0x4,
        // top half 0x8. Facing east (2) and open is 0x6; the old code tested
        // bits of the raw value, so 0x6 matched both the east and the west face.
        byte open = 0x2 | 0x4;

        assertTrue(WallMatcher.matchesAttachment(Material.TRAP_DOOR, open, BlockFace.WEST));
        assertFalse(WallMatcher.matchesAttachment(Material.TRAP_DOOR, open, BlockFace.EAST));
    }

    @Test
    public void theLowestTrapDoorDirectionIsHandledToo() {
        // direction 0 is a valid facing; it must not be confused with "no match"
        assertTrue(WallMatcher.matchesAttachment(Material.TRAP_DOOR, (byte) 0, BlockFace.NORTH));
        assertFalse(WallMatcher.matchesAttachment(Material.TRAP_DOOR, (byte) 0, BlockFace.SOUTH));
    }

    @Test
    public void aFloorLeverIsNotAWallAttachment() {
        // floor levers use data 5..8, which is not a wall direction
        assertFalse(WallMatcher.matchesAttachment(Material.LEVER, (byte) 5, BlockFace.WEST));
        assertFalse(WallMatcher.matchesAttachment(Material.LEVER, (byte) 5, BlockFace.EAST));
    }

    @Test
    public void aWallLeverIsStillMatched() {
        // wall lever data 1..4 are the directions
        assertTrue(WallMatcher.matchesAttachment(Material.LEVER, (byte) 4, BlockFace.EAST));
    }

    @Test
    public void unrelatedBlocksNeverMatch() {
        assertFalse(WallMatcher.matchesAttachment(Material.CHEST, SIGN_EAST, BlockFace.WEST));
    }
}
