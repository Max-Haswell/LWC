package com.griefcraft.lwc;

import com.griefcraft.util.matchers.DoorMatcher;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Rules for doors from mods, which have no Material and are recognised by the
 * vanilla door data bit instead (#879).
 *
 * The pure helpers tested here are what the matcher and the doors module use at
 * runtime; the block-level checks around them only read the world.
 */
public class ModdedDoorTest {

    private static final int DOOR_ID = 6307;

    @Test
    public void topHalfHasBitEight() {
        assertEquals(0x8, DoorMatcher.TOP_HALF_BIT);
        assertEquals(0x4, DoorMatcher.OPEN_BIT);
    }

    @Test
    public void stackedSameBlockWithBitIsADoor() {
        // bottom half: no 0x8, top half: 0x8
        assertTrue(DoorMatcher.isDoorPair(DOOR_ID, DOOR_ID, (byte) 0x8));
        assertTrue(DoorMatcher.isDoorPair(DOOR_ID, DOOR_ID, (byte) 0x9));
    }

    @Test
    public void sameBlockWithoutBitIsNotADoor() {
        // two blocks of the same id stacked, but no door bit: not a door
        assertFalse(DoorMatcher.isDoorPair(DOOR_ID, DOOR_ID, (byte) 0x0));
        assertFalse(DoorMatcher.isDoorPair(DOOR_ID, DOOR_ID, (byte) 0x4));
    }

    @Test
    public void differentBlocksAreNotADoor() {
        assertFalse(DoorMatcher.isDoorPair(DOOR_ID, 54, (byte) 0x8));
    }

    @Test
    public void invalidIdsAreNeverDoors() {
        assertFalse(DoorMatcher.isDoorPair(0, 0, (byte) 0x8));
        assertFalse(DoorMatcher.isDoorPair(-1, -1, (byte) 0x8));
    }

    @Test
    public void doubleDoorNeedsSameFacing() {
        // both bottom halves, facing east (0x0), open bit may differ
        assertTrue(DoorMatcher.isDoubleDoorPartner(DOOR_ID, (byte) 0x0, DOOR_ID, (byte) 0x0));
        assertTrue(DoorMatcher.isDoubleDoorPartner(DOOR_ID, (byte) 0x0, DOOR_ID, (byte) 0x4));
    }

    @Test
    public void differentFacingIsNotADoubleDoor() {
        assertFalse(DoorMatcher.isDoubleDoorPartner(DOOR_ID, (byte) 0x0, DOOR_ID, (byte) 0x1));
    }

    @Test
    public void topHalfIsNeverADoubleDoorPartner() {
        assertFalse(DoorMatcher.isDoubleDoorPartner(DOOR_ID, (byte) 0x0, DOOR_ID, (byte) 0x8));
        assertFalse(DoorMatcher.isDoubleDoorPartner(DOOR_ID, (byte) 0x8, DOOR_ID, (byte) 0x0));
    }

    @Test
    public void differentBlocksAreNotADoubleDoor() {
        assertFalse(DoorMatcher.isDoubleDoorPartner(DOOR_ID, (byte) 0x0, 54, (byte) 0x0));
    }
}
