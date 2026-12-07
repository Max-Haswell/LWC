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

import com.griefcraft.util.ProtectionFinder;
import com.griefcraft.util.SetUtil;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.EnumSet;
import java.util.Set;

/**
 * Matches wall entities
 * TODO fix buttons and levers
 */
public class WallMatcher implements ProtectionFinder.Matcher {

    /**
     * Blocks that can be attached to the wall and be protected.
     * This assumes that the block is DESTROYED if the wall they are attached to is broken.
     */
    public static final Set<Material> PROTECTABLES_WALL = EnumSet.of(Material.WALL_SIGN);

    /**
     * Those evil levers and buttons have all different bits for directions. Gah!
     */
    public static final Set<Material> PROTECTABLES_LEVERS_ET_AL = EnumSet.of(Material.STONE_BUTTON, Material.LEVER);

    /**
     * Same as PROTECTABLE_WALL, except the facing direction is reversed,
     * such as trap doors
     */
    public static final Set<Material> PROTECTABLES_TRAP_DOORS = EnumSet.of(Material.TRAP_DOOR);

    /**
     * Possible faces around the base block that protections could be at
     */
    public static final BlockFace[] POSSIBLE_FACES = new BlockFace[]{ BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST };

    static {
        SetUtil.addToSetWithoutNull(PROTECTABLES_WALL, Material.getMaterial(177)); // Wall banner
        SetUtil.addToSetWithoutNull(PROTECTABLES_TRAP_DOORS, Material.getMaterial(167)); // Iron trap door
    }

    public boolean matches(ProtectionFinder finder) {
        // The block we are working on
        Block block = finder.getBaseBlock().getBlock();

        // Match wall signs to the wall it's attached to
        for (BlockFace blockFace : POSSIBLE_FACES) {
            Block face; // the relative block

            if ((face = block.getRelative(blockFace)) != null) {
                // Try and match it
                Block matched = tryMatchBlock(face, blockFace);

                // We found something ..! Try and load the protection
                if (matched != null) {
                    finder.addBlock(matched);
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Try and match a wall block
     *
     * @param block
     * @param matchingFace
     * @return
     */
    private Block tryMatchBlock(Block block, BlockFace matchingFace) {
        return block != null && matchesAttachment(block.getType(), block.getData(), matchingFace) ? block : null;
    }

    /**
     * Does a block of the given type and data value, standing next to the base
     * block on the given face, belong to that base block?
     * <p/>
     * Split out of {@link #tryMatchBlock(Block, BlockFace)} so the data value
     * rules can be checked without a server. The block sits on the opposite side
     * of {@code matchingFace}: a sign facing east is attached to the block west
     * of it.
     *
     * @param type         the material of the attached block
     * @param direction    its data value
     * @param matchingFace the face of the base block the attached block is on
     * @return TRUE if it is attached to the base block
     */
    public static boolean matchesAttachment(Material type, byte direction, BlockFace matchingFace) {
        // Blocks such as wall signs.
        //
        // The data value of a wall sign is not a bit field: it is one of 2, 3, 4
        // and 5 (north, south, west, east), so "value & 0x04 == 0x04" was true
        // for BOTH 4 and 5. The two values were therefore indistinguishable, and
        // a protection lookup could walk into (and cache) the wrong block.
        // Compare the value instead of testing bits - with the face the sign
        // points at, which is the convention the original table used: a sign
        // with data 5 is handled as the block on the east side.
        if (PROTECTABLES_WALL.contains(type)) {
            byte EAST = 0x05;
            byte WEST = 0x04;
            byte SOUTH = 0x03;
            byte NORTH = 0x02;

            return (matchingFace == BlockFace.EAST && direction == EAST)
                    || (matchingFace == BlockFace.WEST && direction == WEST)
                    || (matchingFace == BlockFace.SOUTH && direction == SOUTH)
                    || (matchingFace == BlockFace.NORTH && direction == NORTH);
        }

        // Levers, buttons
        if (PROTECTABLES_LEVERS_ET_AL.contains(type)) {
            byte EAST = 0x4;
            byte WEST = 0x3;
            byte SOUTH = 0x1;
            byte NORTH = 0x2;
            byte facing = (byte) (direction & 0x7);

            return (matchingFace == BlockFace.EAST && facing == EAST)
                    || (matchingFace == BlockFace.WEST && facing == WEST)
                    || (matchingFace == BlockFace.SOUTH && facing == SOUTH)
                    || (matchingFace == BlockFace.NORTH && facing == NORTH);
        }

        // Blocks such as trap doors. Their data carries the direction in the two
        // lowest bits, the open state in 0x4 and the top half in 0x8, so the
        // direction has to be masked off before it is compared; testing bits of
        // the raw value matched an open trap door (e.g. 0x6) as if it were
        // facing both east and west.
        if (PROTECTABLES_TRAP_DOORS.contains(type)) {
            byte EAST = 0x2;
            byte WEST = 0x3;
            byte SOUTH = 0x0;
            byte NORTH = 0x1;
            byte facing = (byte) (direction & 0x3);

            return (matchingFace == BlockFace.WEST && facing == EAST)
                    || (matchingFace == BlockFace.EAST && facing == WEST)
                    || (matchingFace == BlockFace.NORTH && facing == SOUTH)
                    || (matchingFace == BlockFace.SOUTH && facing == NORTH);
        }

        return false;
    }

}