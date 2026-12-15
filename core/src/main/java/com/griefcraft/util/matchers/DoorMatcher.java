/*
 * Copyright 2011 Tyler Blair. All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification, are
 * permitted provided that the following conditions are met:
 *
 *    1. Redistributions of source code must retain the above copyright notice, this list of
 *       conditions and the following disclaimer.
 *
 *    2. Redistributions in binary form must reproduce the above copyright notice, this list
 *       of conditions and the following disclaimer in the documentation and/or other materials
 *       provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE AUTHOR ''AS IS'' AND ANY EXPRESS OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE AUTHOR OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
 * ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 * The views and conclusions contained in the software and documentation are those of the
 * authors and contributors and should not be interpreted as representing official policies,
 * either expressed or implied, of anybody else.
 */

package com.griefcraft.util.matchers;

import com.griefcraft.lwc.LWC;
import com.griefcraft.util.ProtectionFinder;
import com.griefcraft.util.SetUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;

import java.util.EnumSet;
import java.util.Set;

/**
 * Matches doors (both Iron & Wooden)
 */
public class DoorMatcher implements ProtectionFinder.Matcher {

    public static final Set<Material> PROTECTABLES_DOORS = EnumSet.of(Material.WOODEN_DOOR, Material.IRON_DOOR_BLOCK);
    public static final Set<Material> WOODEN_DOORS = EnumSet.of(Material.WOODEN_DOOR); // doors that open when clicked
    public static final Set<Material> PRESSURE_PLATES = EnumSet.of(Material.STONE_PLATE, Material.WOOD_PLATE);
    public static final Set<Material> FENCE_GATES = EnumSet.of(Material.FENCE_GATE);
    public static final Set<Material> TRAP_DOORS = EnumSet.of(Material.TRAP_DOOR);

    static {
        // MC 1.8 blocks
        SetUtil.addToSetWithoutNull(PROTECTABLES_DOORS, Material.getMaterial(193)); // Spruce Door
        SetUtil.addToSetWithoutNull(PROTECTABLES_DOORS, Material.getMaterial(194)); // Birch Door
        SetUtil.addToSetWithoutNull(PROTECTABLES_DOORS, Material.getMaterial(195)); // Jungle Door
        SetUtil.addToSetWithoutNull(PROTECTABLES_DOORS, Material.getMaterial(196)); // Acacia Door
        SetUtil.addToSetWithoutNull(PROTECTABLES_DOORS, Material.getMaterial(197)); // Dark Oak Door

        SetUtil.addToSetWithoutNull(WOODEN_DOORS, Material.getMaterial(193)); // Spruce Door
        SetUtil.addToSetWithoutNull(WOODEN_DOORS, Material.getMaterial(194)); // Birch Door
        SetUtil.addToSetWithoutNull(WOODEN_DOORS, Material.getMaterial(195)); // Jungle Door
        SetUtil.addToSetWithoutNull(WOODEN_DOORS, Material.getMaterial(196)); // Acacia Door
        SetUtil.addToSetWithoutNull(WOODEN_DOORS, Material.getMaterial(197)); // Dark Oak Door

        SetUtil.addToSetWithoutNull(FENCE_GATES, Material.getMaterial(183)); // Spruce Fence Gate
        SetUtil.addToSetWithoutNull(FENCE_GATES, Material.getMaterial(184)); // Birch Fence Gate
        SetUtil.addToSetWithoutNull(FENCE_GATES, Material.getMaterial(185)); // Jungle Fence Gate
        SetUtil.addToSetWithoutNull(FENCE_GATES, Material.getMaterial(186)); // Dark Oak Fence Gate
        SetUtil.addToSetWithoutNull(FENCE_GATES, Material.getMaterial(187)); // Acacia Fence Gate

        SetUtil.addToSetWithoutNull(TRAP_DOORS, Material.getMaterial(167)); // Iron trap door
    }

    private static final BlockFace[] faces = new BlockFace[] {
            BlockFace.EAST, BlockFace.WEST, BlockFace.NORTH, BlockFace.SOUTH
    };

    /**
     * Data bit set on the top half of a door
     */
    public static final byte TOP_HALF_BIT = 0x8;

    /**
     * Data bit set on a door that is currently open
     */
    public static final byte OPEN_BIT = 0x4;

    /**
     * Data bits holding the direction a door faces
     */
    public static final byte FACING_MASK = 0x3;

    /**
     * Is this block half of a door that comes from a mod?
     * <p/>
     * A block from a mod has no <code>Material</code> (Bukkit only knows the
     * vanilla blocks), so it can never be in {@link #PROTECTABLES_DOORS} and
     * LWC used to protect only the half that was clicked (#879). Doors in
     * Minecraft are two blocks tall, the top half carries bit <code>0x8</code>,
     * and that is a property of <code>BlockDoor</code> itself, not of the
     * material - so it holds for every mod that reuses the vanilla door class.
     * <p/>
     * The check is deliberately strict: a null material (so it cannot be a
     * vanilla block) <b>and</b> two stacked blocks of the same id where the top
     * one has <code>0x8</code>. Mods with their own door logic and their own
     * data layout cannot be covered without their own API, and this way we
     * never guess wrong about a vanilla block.
     *
     * @param block the block to check
     * @return TRUE if the block is one half of a modded door
     */
    public static boolean isModdedDoor(Block block) {
        if (block == null || block.getType() != null) {
            return false;
        }

        int typeId = block.getTypeId();

        if (typeId <= 0) {
            return false;
        }

        // the top half carries 0x8, the bottom half does not
        if ((block.getData() & TOP_HALF_BIT) != 0) {
            if (block.getY() <= 0) {
                return false;
            }

            Block below = block.getRelative(BlockFace.DOWN);
            return below.getTypeId() == typeId;
        }

        if (block.getY() >= 255) {
            return false;
        }

        Block above = block.getRelative(BlockFace.UP);
        return isDoorPair(typeId, above.getTypeId(), above.getData());
    }

    /**
     * Get the bottom half of a (possibly modded) door block
     *
     * @param block either half of the door
     * @return the bottom half, or null if the block is not a door
     */
    public static Block getBottomHalf(Block block) {
        if (block == null) {
            return null;
        }

        if ((block.getData() & TOP_HALF_BIT) != 0 && block.getY() > 0) {
            return block.getRelative(BlockFace.DOWN);
        }

        return block;
    }

    /**
     * Do these two vertically stacked blocks form a door?
     * <p/>
     * Pure helper around {@link #isModdedDoor(Block)} so the rule can be tested
     * without a server: same block id, and the upper one carries bit 0x8.
     *
     * @param lowerId   id of the lower block
     * @param upperId   id of the upper block
     * @param upperData data of the upper block
     * @return TRUE if they are the two halves of one door
     */
    public static boolean isDoorPair(int lowerId, int upperId, byte upperData) {
        return lowerId > 0 && lowerId == upperId && (upperData & TOP_HALF_BIT) != 0;
    }

    /**
     * Could these two bottom-level blocks be the two halves of a double door?
     * <p/>
     * Same id, both at the bottom level (bit 0x8 clear), facing the same way.
     * The open bit 0x4 is ignored: one half may already be open.
     *
     * @param id        id of the clicked block
     * @param data      data of the clicked block
     * @param otherId   id of the neighbour
     * @param otherData data of the neighbour
     * @return TRUE if the neighbour may be the other half of a double door
     */
    public static boolean isDoubleDoorPartner(int id, byte data, int otherId, byte otherData) {
        return id > 0 && id == otherId
                && (data & TOP_HALF_BIT) == 0
                && (otherData & TOP_HALF_BIT) == 0
                && (data & FACING_MASK) == (otherData & FACING_MASK);
    }

    public boolean matches(ProtectionFinder finder) {
        BlockState baseBlockState = finder.getBaseBlock();
        Block block = baseBlockState.getBlock();

        // Doors from mods have no Material, so none of the sets below can match
        // them; match them by id and the 0x8 door bit instead (#879).
        if (baseBlockState.getType() == null && isModdedDoor(block)) {
            Block bottomHalf = getBottomHalf(block);

            finder.addBlock(bottomHalf);

            // the top half of a door at the ceiling of the world cannot be
            // relative to anything; adding it would NPE on addBlock(Block)
            Block topHalf = bottomHalf == null ? null : bottomHalf.getRelative(BlockFace.UP);

            if (topHalf != null) {
                finder.addBlock(topHalf);
            }

            if (bottomHalf != null) {
                findPressurePlate(finder, bottomHalf);
            }

            return true;
        }

        // Get the block above the base block. getRelative() can hand back null
        // at the top of a world: the same null guard the wall and chest matchers
        // use, so a door that sits at the ceiling cannot throw out of a lookup.
        Block aboveBaseBlock = block.getRelative(BlockFace.UP);

        // Get the block above the block above the base block
        Block aboveAboveBaseBlock = aboveBaseBlock == null ? null : aboveBaseBlock.getRelative(BlockFace.UP);

        // look for door if they're clicking a pressure plate
        if (PRESSURE_PLATES.contains(baseBlockState.getType()) || (aboveBaseBlock != null && PRESSURE_PLATES.contains(aboveBaseBlock.getType()))) {
            Block pressurePlate = PRESSURE_PLATES.contains(baseBlockState.getType()) ? block : aboveBaseBlock;

            for (BlockFace face : faces) {
                Block relative = pressurePlate.getRelative(face);

                // the same guard as the other matchers: no relative block, no door
                if (relative == null) {
                    continue;
                }

                // only check if it's a door
                if (!PROTECTABLES_DOORS.contains(relative.getType())) {
                    continue;
                }

                // create a protection finder
                ProtectionFinder doorFinder = new ProtectionFinder(LWC.getInstance());

                // attempt to match the door
                if (doorFinder.matchBlocks(relative)) {
                    // add the blocks it matched
                    for (BlockState found : doorFinder.getBlocks()) {
                        finder.addBlock(found);
                    }

                    // add the pressure plate
                    finder.addBlock(pressurePlate);
                    return true;
                }
            }
        }

        // Match the block UNDER the door
        if(aboveAboveBaseBlock != null && aboveBaseBlock != null
                && PROTECTABLES_DOORS.contains(aboveAboveBaseBlock.getType()) && PROTECTABLES_DOORS.contains(aboveBaseBlock.getType())) {
            finder.addBlock(aboveAboveBaseBlock);
            finder.addBlock(aboveBaseBlock);
            findPressurePlate(finder, aboveBaseBlock);
            return true;
        }

        // Match the bottom half of the door: the base block is the bottom half,
        // so the other half is the block above it. The second block here used to
        // be getRelative(DOWN) - one block BELOW the door - which put an
        // unrelated block into the protection: it ended up in the cache as part
        // of this protection (ProtectionCache maps every block of the finder),
        // and a chest standing under a door became an alias for that door.
        else if (aboveBaseBlock != null && PROTECTABLES_DOORS.contains(aboveBaseBlock.getType())) {
            finder.addBlock(aboveBaseBlock);
            findPressurePlate(finder, block);
            return true;
        }

        // Match the top half of the door: the base block is the top half, so
        // the other half is the block below it (and the base is added already).
        else if (PROTECTABLES_DOORS.contains(baseBlockState.getType())) {
            Block bottomHalf = block.getRelative(BlockFace.DOWN);

            // no block below a block at the bottom of the world: a null relative
            // would NPE in addBlock(Block) and findPressurePlate
            if (bottomHalf == null) {
                return false;
            }

            finder.addBlock(bottomHalf);
            findPressurePlate(finder, bottomHalf);
            return true;
        }

        return false;
    }

    /**
     * The two block heights that make up a door.
     * <p/>
     * Taken out of {@link #matches(ProtectionFinder)} so the rule can be tested
     * without a server: a door is exactly two blocks tall, and the pair is
     * always (bottom, bottom + 1) regardless of which half was clicked.
     *
     * @param baseY   the Y of the clicked block
     * @param topHalf true if the clicked block is the upper half (bit 0x8)
     * @return the two Y values of the door, bottom first
     */
    public static int[] doorHeights(int baseY, boolean topHalf) {
        int bottom = topHalf ? baseY - 1 : baseY;

        return new int[]{bottom, bottom + 1};
    }

    /**
     * Found a pressure plate that is around a specific block
     *
     * @param finder
     * @param block
     */
    private void findPressurePlate(ProtectionFinder finder, Block block) {
        for (BlockFace face : faces) {
            Block relative = block.getRelative(face);

            // the same null guard as the other matchers
            if (relative == null) {
                continue;
            }

            if (PRESSURE_PLATES.contains(relative.getType())) {
                finder.addBlock(relative);
            }
        }
    }

}
