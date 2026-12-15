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

package com.griefcraft.modules.doors;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Flag;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCReloadEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import com.griefcraft.util.config.Configuration;
import com.griefcraft.util.matchers.DoorMatcher;
import com.griefcraft.util.matchers.WallMatcher;
import org.bukkit.Effect;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;

public class DoorsModule extends JavaModule {

    /**
     * The amount of server ticks there usually are per second
     */
    private final static int TICKS_PER_SECOND = 20;

    /**
     * The course of action for opening doors
     */
    enum Action {

        /**
         * The door should automatically open and then close
         */
        OPEN_AND_CLOSE,

        /**
         * The doors should just be opened, not closed after a set amount of time
         */
        TOGGLE;

        /**
         * Resolve an Action using its case insensitive name
         *
         * @param name
         * @return
         */
        public static Action resolve(String name) {
            for (Action action : values()) {
                if (action.toString().equalsIgnoreCase(name)) {
                    return action;
                }
            }

            return null;
        }

    }

    /**
     * The configuration file
     */
    private final Configuration configuration = Configuration.load("doors.yml");

    /**
     * The LWC object, set by load ()
     */
    private LWC lwc;

    /**
     * The current action to use, default to toggling the door open and closed
     */
    private Action action = Action.TOGGLE;

    @Override
    public void load(LWC lwc) {
        this.lwc = lwc;
        loadAction();
    }

    /**
     * Re-read doors.action.
     * <p/>
     * Every other setting of this module (enabled, interval, doubleDoors) is
     * read on use, so /lwc admin reload applies them immediately - only the
     * action was read once, in load(), and a server owner who switched
     * doors.action to openAndClose kept the old toggle until the server was
     * restarted.
     *
     * @param event the reload event
     */
    @Override
    public void onReload(LWCReloadEvent event) {
        loadAction();
    }

    @Override
    public void onProtectionInteract(LWCProtectionInteractEvent event) {
        if (event.getResult() == Result.CANCEL || !isEnabled()) {
            return;
        }

        // The more important check
        if (!event.canAccess()) {
            return;
        }

        Protection protection = event.getProtection();
        Block block = event.getEvent().getClickedBlock(); // The block they actually clicked :)
        Player player = event.getPlayer();

        // Doors from mods are not in any of the sets below, because Bukkit has
        // no Material for them; they are recognised by the vanilla door data
        // bit instead (#879).
        boolean moddedDoor = block.getType() == null && DoorMatcher.isModdedDoor(block);

        // Check if the block is even something that should be opened
        if (!moddedDoor && !isValid(block.getType())) {
            return;
        }

        // Are we looking at the top half?
        // If we are, we need to get the bottom half instead
        if (!moddedDoor && !WallMatcher.PROTECTABLES_TRAP_DOORS.contains(block.getType()) && (block.getData() & 0x8) == 0x8) {
            // Inspect the bottom half instead, fool!
            block = block.getRelative(BlockFace.DOWN);
        } else if (moddedDoor) {
            block = DoorMatcher.getBottomHalf(block);
        }

        // a door at the bottom of the world has no half below it: the relative
        // block is null, and the dereferences below would NPE
        if (block == null) {
            return;
        }

        // Should we look for double doors?
        boolean doubleDoors = usingDoubleDoors();

        // The BOTTOM half of the other side of the double door
        Block doubleDoorBlock = null;

        // Only waste CPU if we need the double door block
        if (doubleDoors) {
            doubleDoorBlock = getDoubleDoor(block);

            if (doubleDoorBlock != null) {
                Protection other = lwc.findProtection(doubleDoorBlock.getLocation());
                if (!lwc.canAccessProtection(player, other)) {
                    doubleDoorBlock = null; // don't open the other door :-)
                }
            }
        }

        // toggle the other side of the door open
        // A modded door has no Material, so we cannot tell a wooden door (the
        // mod opens it itself when clicked) from an iron one (LWC has to set
        // the state). That is a property of the mod, so it is a config option.
        boolean opensWhenClicked;

        if (moddedDoor) {
            opensWhenClicked = configuration.getBoolean("doors.moddedDoorsOpenWhenClicked", true);
        } else {
            opensWhenClicked = DoorMatcher.WOODEN_DOORS.contains(block.getType())
                    || DoorMatcher.FENCE_GATES.contains(block.getType())
                    || block.getType() == Material.TRAP_DOOR;
        }

        changeDoorStates(true, (opensWhenClicked ? null : block) /* opens when clicked */, doubleDoorBlock);

        if (action == Action.OPEN_AND_CLOSE || protection.hasFlag(Flag.Type.AUTOCLOSE)) {
            // Abuse the fact that we still use final variables inside the task
            // The double door block object is initially only assigned if we need
            // it, so we just create a second variable ^^
            final Block finalBlock = block;
            final Block finalDoubleDoorBlock = doubleDoorBlock;

            // What the door is made of, recorded now: a Block is only a
            // position, so by the time the task runs the door may have been
            // broken and the same coordinates filled with something else. The
            // task used to toggle 0x4 on whatever stood there - a broken door
            // is AIR (data 0, the guard below skips it), but a block placed in
            // the doorway was toggled for no reason.
            final int finalTypeId = block.getTypeId();

            // Calculate the wait time
            // This is basically Interval * TICKS_PER_SECOND
            int wait = getAutoCloseInterval() * TICKS_PER_SECOND;

            // Create the task
            // If we are set to close the door after a set period, let's create a sync task for it
            lwc.getPlugin().getServer().getScheduler().scheduleSyncDelayedTask(lwc.getPlugin(), new Runnable() {
                public void run() {

                    // the door is gone (broken, or the chunk was unloaded and
                    // reloaded with something else in its place): there is
                    // nothing to close
                    if (finalBlock.getTypeId() != finalTypeId) {
                        return;
                    }

                    // Essentially all we need to do is reset the door states
                    // But DO NOT open the door if it's closed !
                    changeDoorStates(false, finalBlock, finalDoubleDoorBlock);

                }
            }, wait);
        }

    }

    /**
     * Change all of the given door states to be inverse; that is, if a door is open, it will be closed afterwards.
     * If the door is closed, it will become open.
     * <p/>
     * Note that the blocks given must be the bottom block of the door.
     *
     * @param allowDoorToOpen If FALSE, and the door is currently CLOSED, it will NOT be opened!
     * @param doors Blocks given must be the bottom block of the door
     */
    private void changeDoorStates(boolean allowDoorToOpen, Block... doors) {
        for (Block door : doors) {
            if (door == null) {
                continue;
            }

            // If we aren't allowing the door to open, check if it's already closed
            if (!allowDoorToOpen && (door.getData() & 0x4) == 0) {
                // The door is already closed and we don't want to open it
                // the bit 0x4 is set when the door is open
                continue;
            }

            // Get the top half of the door. A door at the ceiling of the world
            // has no block above it: the relative block is null and the
            // dereferences below would NPE. The bottom half still toggles.
            Block topHalf = door.getRelative(BlockFace.UP);

            // Now xor both data values with 0x4, the flag that states if the door is open
            door.setData((byte) (door.getData() ^ 0x4));

            // Play the door open/close sound
            door.getWorld().playEffect(door.getLocation(), Effect.DOOR_TOGGLE, 0);

            // A trap door is one block tall: the block above it is not its other
            // half, and isValid() answers true for anything in the door sets -
            // so a trap door with a fence gate above it toggled that fence gate
            // every time the trap door was opened.
            if (WallMatcher.PROTECTABLES_TRAP_DOORS.contains(door.getType())) {
                continue;
            }

            if (topHalf == null) {
                continue;
            }

            // Only change the block above it if it is something we can open or close.
            // A modded door always has its top half directly above (#879).
            if (door.getType() == null ? topHalf.getTypeId() == door.getTypeId() : isValid(topHalf.getType())) {
                topHalf.setData((byte) (topHalf.getData() ^ 0x4));
            }
        }
    }

    /**
     * Get the double door for the given block
     *
     * @param block
     * @return
     */
    private Block getDoubleDoor(Block block) {
        boolean moddedDoor = block.getType() == null && DoorMatcher.isModdedDoor(block);

        if (!moddedDoor && !isValid(block.getType())) {
            return null;
        }

        // A modded door has no Material to look for, so match the neighbouring
        // block by id and the door data bits instead.
        if (moddedDoor) {
            int typeId = block.getTypeId();
            byte data = block.getData();

            for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                Block relative = block.getRelative(face);

                // a relative block at the world edge can be null
                if (relative == null) {
                    continue;
                }

                // The other door of a pair: same block, both at the bottom
                // level, facing the same way. Only a door next to another door
                // can form a double door.
                if (DoorMatcher.isDoubleDoorPartner(typeId, data, relative.getTypeId(), relative.getData())) {
                    return relative;
                }
            }

            return null;
        }

        // The vanilla half is matched with the same rule: looking only for the
        // *material* also accepted a neighbouring door that is a different one -
        // its top half (bit 0x8 set, i.e. the block above a door in a corner) or
        // a door facing another way. Toggling 0x4 on either of those opened or
        // closed a door nobody clicked, and both are "doors" by material, so the
        // lookup never noticed.
        for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Block relative = block.getRelative(face);

            // a relative block at the world edge can be null
            if (relative == null) {
                continue;
            }

            if (!DoorMatcher.PROTECTABLES_DOORS.contains(relative.getType())) {
                continue;
            }

            if (DoorMatcher.isDoubleDoorPartner(block.getTypeId(), block.getData(), relative.getTypeId(), relative.getData())) {
                return relative;
            }
        }

        return null;
    }

    /**
     * Check if automatic door opening is enabled
     *
     * @return
     */
    public boolean isEnabled() {
        return configuration.getBoolean("doors.enabled", true);
    }

    /**
     * Check if the material is auto openable/closable
     *
     * @param material
     * @return
     */
    private boolean isValid(Material material) {
        if (DoorMatcher.PROTECTABLES_DOORS.contains(material)) {
            return true;
        }

        else if (DoorMatcher.FENCE_GATES.contains(material)) {
            return true;
        }

        if (WallMatcher.PROTECTABLES_TRAP_DOORS.contains(material)) {
            return true;
        }

        return false;
    }

    /**
     * Get the amount of seconds after opening a door it should be closed
     *
     * @return
     */
    private int getAutoCloseInterval() {
        return configuration.getInt("doors.interval", 3);
    }

    /**
     * Get if we are allowing double doors to be used
     *
     * @return
     */
    private boolean usingDoubleDoors() {
        return configuration.getBoolean("doors.doubleDoors", true);
    }

    /**
     * Load the action from the configuration
     */
    private void loadAction() {
        this.action = resolveAction(configuration.getString("doors.action", "toggle"));
    }

    /**
     * Resolve the configured action, defaulting to toggling the door.
     * <p/>
     * {@code getString()} answers null when the key is missing from doors.yml
     * (an admin trimmed the file, or it was written by an older LWC) and the
     * former {@code strAction.equalsIgnoreCase(...)} threw out of load(), i.e.
     * the whole plugin refused to start because of an optional door setting.
     *
     * @param strAction the value read from the configuration, may be null
     * @return the action to use, never null
     */
    static Action resolveAction(String strAction) {
        if (strAction != null && strAction.equalsIgnoreCase("openAndClose")) {
            return Action.OPEN_AND_CLOSE;
        }

        return Action.TOGGLE;
    }

}
