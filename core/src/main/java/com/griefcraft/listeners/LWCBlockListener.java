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

package com.griefcraft.listeners;

import com.griefcraft.cache.ProtectionCache;
import com.griefcraft.lwc.LWC;
import com.griefcraft.lwc.LWCPlugin;
import com.griefcraft.lwc.MessageParser;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.event.LWCProtectionDestroyEvent;
import com.griefcraft.scripting.event.LWCProtectionRegisterEvent;
import com.griefcraft.scripting.event.LWCProtectionRegistrationPostEvent;
import com.griefcraft.scripting.event.LWCRedstoneEvent;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.matchers.DoubleChestMatcher;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.material.MaterialData;
import org.bukkit.material.PistonBaseMaterial;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;

public class LWCBlockListener implements Listener {

    /**
     * The plugin instance
     */
    private LWCPlugin plugin;

    /**
     * A set of blacklisted blocks
     */
    private final Set<Integer> blacklistedBlocks = new HashSet<Integer>();

    public LWCBlockListener(LWCPlugin plugin) {
        this.plugin = plugin;
        loadAndProcessConfig();
    }

    @EventHandler
    public void onBlockRedstoneChange(BlockRedstoneEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Block block = event.getBlock();

        if (block == null) {
            return;
        }

        Protection protection = lwc.findProtection(block.getLocation());

        if (protection == null) {
            return;
        }

        LWCRedstoneEvent evt = new LWCRedstoneEvent(event, protection);
        lwc.getModuleLoader().dispatchEvent(evt);

        if (evt.isCancelled()) {
            event.setNewCurrent(event.getOldCurrent());
        }
    }

    @EventHandler
    public void onStructureGrow(StructureGrowEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = LWC.getInstance();
        // the blocks that were changed / replaced
        List<BlockState> blocks = event.getBlocks();

        // A tree that grows into a protected chest replaces it, and this is the
        // only place that can stop it. With no database (a reload, a startup
        // whose connection failed) the lookup below answered null for every
        // block, so the loop quietly allowed all of them: the chest was eaten by
        // the tree and nothing said why. Refuse the growth and say so once.
        if (lwc.getPhysicalDatabase() == null) {
            lwc.log("A structure change was not checked against LWC protections: the database is not "
                    + "connected. The change was cancelled to protect existing protections.");
            event.setCancelled(true);
            return;
        }

        for (BlockState block : blocks) {
            if (block == null) {
                continue;
            }

            if (!lwc.isProtectable(block.getBlock())) {
                continue;
            }

            // we don't have the block id of the block before it
            // so we have to do some raw lookups (these are usually cache hits however, at least!)
            Protection protection = lwc.getPhysicalDatabase().loadProtection(
                    block.getWorld().getName(), block.getX(), block.getY(), block.getZ());

            if (protection != null) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onSignChange(SignChangeEvent event) {
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Block block = event.getBlock();
        Player player = event.getPlayer();

        if (block == null) {
            return;
        }

        Protection protection = lwc.findProtection(block.getLocation());

        if (protection == null) {
            return;
        }

        boolean canAccess = lwc.canAccessProtection(player, protection);

        if (!canAccess) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Player player = event.getPlayer();
        Block block = event.getBlock();

        boolean ignoreBlockDestruction = Boolean.parseBoolean(lwc.resolveProtectionConfiguration(block, "ignoreBlockDestruction"));

        if (ignoreBlockDestruction) {
            return;
        }

        ProtectionCache cache = lwc.getProtectionCache();
        String cacheKey = cache.cacheKey(block.getLocation());

        // In the event they place a block, remove any known nulls there
        if (cache.isKnownNull(cacheKey)) {
            cache.remove(cacheKey);
        }

        Protection protection = lwc.findProtection(block.getLocation());

        if (protection == null) {
            return;
        }

        boolean canAccess = lwc.canAccessProtection(player, protection);
        boolean canAdmin = lwc.canAdminProtection(player, protection);

        // when destroying a chest, it's possible they are also destroying a double chest
        // in the event they're trying to destroy a double chest, we should just move
        // the protection to the chest that is not destroyed, if it is not that one already.
        if (protection.isOwner(player) && DoubleChestMatcher.PROTECTABLES_CHESTS.contains(block.getType())) {
            Block doubleChest = lwc.findAdjacentDoubleChest(block);

            if (doubleChest != null) {
                // if they destroyed the protected block we want to move it aye?
                if (lwc.blockEquals(protection.getBlock(), block)) {
                    // correct the block
                    protection.setBlockId(doubleChest.getTypeId());
                    protection.setX(doubleChest.getX());
                    protection.setY(doubleChest.getY());
                    protection.setZ(doubleChest.getZ());
                    protection.saveNow();
                }

                // Repair the cache
                protection.radiusRemoveCache();

                if (protection.getProtectionFinder() != null) {
                    protection.getProtectionFinder().removeBlock(block.getState());
                }

                lwc.getProtectionCache().addProtection(protection);

                return;
            }
        }

        try {
            LWCProtectionDestroyEvent evt = new LWCProtectionDestroyEvent(player, protection, LWCProtectionDestroyEvent.Method.BLOCK_DESTRUCTION, canAccess, canAdmin);
            lwc.getModuleLoader().dispatchEvent(evt);

            if (evt.isCancelled() || !canAccess) {
                event.setCancelled(true);
            }
        } catch (Exception e) {
            event.setCancelled(true);
            lwc.reportInternalError(player, "BLOCK_BREAK", block, e);
        }
    }

    @EventHandler
    public void onBlockPistonRetract(BlockPistonRetractEvent event) {
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Block piston = event.getBlock();
        BlockState state = piston.getState();
        MaterialData data = state.getData();
        BlockFace direction = null;

        // Check the block it pushed directly
        if (data instanceof PistonBaseMaterial) {
            direction = ((PistonBaseMaterial) data).getFacing();
        }

        if (direction == null) {
            return;
        }

        // the block that the piston moved
        Block moved = piston.getRelative(direction, 2);

        // a piston at the edge of a world pushes into nothing; the relative
        // block can be null and the dereference below threw out of the handler
        if (moved == null) {
            return;
        }

        // TODO remove this when spout fixes their shit
        if (moved.getType() == Material.WOODEN_DOOR || moved.getType() == Material.IRON_DOOR_BLOCK) {
            Block below = moved.getRelative(BlockFace.DOWN);

            if (below != null) {
                Block opposite = below.getRelative(direction.getOppositeFace());

                if (opposite != null && lwc.findProtection(opposite.getLocation()) != null) {
                    event.setCancelled(true);
                    return;
                }
            }
        }

        if (lwc.findProtection(moved.getLocation()) != null) {
            event.setCancelled(true);
            return;
        }

        // Issue #921: the protection sits on the block above, not on the block
        // the piston pulls, so a sticky piston could yank the support out from
        // under a locked door and the door simply dropped as an item.
        if (supportsProtectedBlock(lwc, moved)) {
            event.setCancelled(true);
        }
    }

    /**
     * Check whether the block directly above the given one carries a protection,
     * i.e. whether removing the given block would take its support away.
     *
     * @param lwc
     * @param block the block that is about to be moved
     * @return true if something protected stands on it
     */
    private boolean supportsProtectedBlock(LWC lwc, Block block) {
        Block above = block.getRelative(BlockFace.UP);

        for (int i = 0; i < 2; i++) {
            // a relative block at the top of the world can be null; nothing
            // stands above it, so it cannot carry a protection either
            if (above == null) {
                return false;
            }

            Material type = above.getType();

            if (type == Material.AIR || type == Material.WATER || type == Material.LAVA) {
                return false;
            }

            // doors, plates, trap doors and signs all live one or two blocks up
            if (lwc.findProtection(above.getLocation()) != null) {
                return true;
            }

            above = above.getRelative(BlockFace.UP);
        }

        return false;
    }

    @EventHandler
    public void onBlockPistonExtend(BlockPistonExtendEvent event) {
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Block piston = event.getBlock();
        BlockState state = piston.getState();
        MaterialData data = state.getData();
        BlockFace direction = null;

        // Check the block it pushed directly
        if (data instanceof PistonBaseMaterial) {
            direction = ((PistonBaseMaterial) data).getFacing();
            Block block = event.getBlock().getRelative(direction);

            // a protected block at the edge of the world cannot be pushed;
            // the relative block can be null and the lookup would NPE
            if (block != null) {
                Protection protection = lwc.findProtection(block.getLocation());

                if (protection != null) {
                    event.setCancelled(true);
                    return;
                }
            }
        }

        // if no direction was found, no point in going on
        if (direction == null) {
            return;
        }

        // Check the affected blocks
        for (int i = 0; i < event.getLength() + 2; i++) {
            Block block = piston.getRelative(direction, i);

            // the affected block can be null (a world edge); nothing at that
            // offset to protect, and the dereference below would NPE
            if (block == null) {
                break;
            }

            Protection protection = lwc.findProtection(block.getLocation());

            // We don't want that!
            if (block.getType() == Material.AIR) {
                break;
            }

            if (protection != null) {
                event.setCancelled(true);
                break;
            }

            // Issue #921, mirrored: pushing the support out from under a locked
            // door has to be refused just like pulling it.
            if (supportsProtectedBlock(lwc, block)) {
                event.setCancelled(true);
                break;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Player player = event.getPlayer();
        Block block = event.getBlockPlaced();

        ProtectionCache cache = lwc.getProtectionCache();
        String cacheKey = cache.cacheKey(block.getLocation());

        // In the event they place a block, remove any known nulls there
        if (cache.isKnownNull(cacheKey)) {
            cache.remove(cacheKey);
        }

        // check if the block is blacklisted
        boolean blockIsBlacklisted = blacklistedBlocks.contains(block.getTypeId()) || blacklistedBlocks.contains(hashCode(block.getTypeId(), block.getData()));

        if (blockIsBlacklisted) {
            // it's blacklisted, check for a protected chest
            for (Protection protection : lwc.findAdjacentProtectionsOnAllSides(block)) {
                if (protection != null) {
                    if (!lwc.canAccessProtection(player, protection) || (protection.getType() == Protection.Type.DONATION && !lwc.canAdminProtection(player, protection))) {
                        // they can't access the protection ..
                        event.setCancelled(true);
                        return;
                    }
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockMultiPlace(BlockMultiPlaceEvent event) {
        // every other handler checks this first: while LWC is disabled (a
        // reload, or after the plugin was switched off) the instance is gone or
        // half torn down, and a cancelled event would be the only sign
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Block block = event.getBlock();

        if (block.getType() == Material.BED_BLOCK) {
            for (BlockState state : event.getReplacedBlockStates()) {
                Protection protection = lwc.findProtection(state);

                if (protection != null) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    /**
     * Used for auto registering placed protections
     */
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onBlockPlaceMonitor(BlockPlaceEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Player player = event.getPlayer();
        Block block = event.getBlockPlaced();

        // Update the cache if a protection is matched here
        Protection current = lwc.findProtection(block.getLocation());
        if (current != null) {
            if (!current.isBlockInWorld()) {
                // Corrupted protection
                lwc.log("Removing corrupted protection: " + current);
                current.remove();
            } else {
                if (current.getProtectionFinder() != null) {
                    current.getProtectionFinder().fullMatchBlocks();
                    lwc.getProtectionCache().addProtection(current);
                }

                return;
            }
        }

        // The placable block must be protectable
        if (!lwc.isProtectable(block)) {
            return;
        }

        // autoRegister would register the protection under a player who has not
        // proven they are this account yet (#714, #805, #660)
        if (lwc.isLoginMissing(player)) {
            return;
        }

        String autoRegisterType = lwc.resolveProtectionConfiguration(block, "autoRegister");

        // is it auto protectable?
        if (!autoRegisterType.equalsIgnoreCase("private") && !autoRegisterType.equalsIgnoreCase("public")) {
            return;
        }

        if (!lwc.hasPermission(player, "lwc.create." + autoRegisterType, "lwc.create", "lwc.protect")) {
            return;
        }

        // Opting out of automatic protection (issues #939, #985). Without this a
        // player who only wants a few locked containers has to /cremove
        // everything else they place, and there is no way for a group to keep
        // the lwc.protect permission while not getting automatic locks.
        if (lwc.getConfiguration().getBoolean("optional.allowOptOut", true) && lwc.hasPermission(player, "lwc.noprotect")) {
            return;
        }

        // Parse the type. The check above already narrowed the value down to
        // "private" or "public", so the valueOf() and the null test that used to
        // follow could never fail or trigger - the "LWC_INVALID_CONFIG_autoRegister"
        // message was unreachable code. Go through matchType() instead, which is
        // the same mapping the rest of the plugin uses.
        Protection.Type type;

        try {
            type = Protection.Type.matchType(autoRegisterType);
        } catch (IllegalArgumentException e) {
            // No auto protect type found
            return;
        }

        if (type == null) {
            lwc.log("Invalid protections.autoRegister value \"" + autoRegisterType + "\"");
            return;
        }

        // If it's a chest, make sure they aren't placing it beside an already registered chest
        if (DoubleChestMatcher.PROTECTABLES_CHESTS.contains(block.getType())) {
            BlockFace[] faces = new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

            for (BlockFace blockFace : faces) {
                Block face = block.getRelative(blockFace);

                // the same null guard the matcher uses: a relative block at the
                // edge of a world can be null
                if (face == null) {
                    continue;
                }

                //They're placing it beside a chest, check if it's already protected
                if (face.getType() == block.getType()) {
                    if (lwc.findProtection(face.getLocation()) != null) {
                        return;
                    }
                }
            }
        }

        try {
            LWCProtectionRegisterEvent evt = new LWCProtectionRegisterEvent(player, block);
            lwc.getModuleLoader().dispatchEvent(evt);

            // something cancelled registration
            if (evt.isCancelled()) {
                return;
            }

            // All good!

            // the auto-register runs on a plain block placement, i.e. exactly
            // when a database that is gone (reload, failed startup) would be hit;
            // the NPE that used to come out of here was reported to the player
            // as an internal error
            if (lwc.getPhysicalDatabase() == null) {
                lwc.sendLocale(player, "protection.interact.create.failed");
                return;
            }

            Protection protection = lwc.getPhysicalDatabase().registerProtection(block.getTypeId(), type, block.getWorld().getName(), player.getUniqueId().toString(), "", block.getX(), block.getY(), block.getZ());

            // registerProtection() returns null when the row cannot be read
            // back right after the INSERT. The "created successfully" message
            // used to be sent either way, telling the player an auto-registered
            // chest was locked when nothing had been saved.
            if (protection == null) {
                lwc.sendLocale(player, "protection.interact.create.failed");
                return;
            }

            if (!Boolean.parseBoolean(lwc.resolveProtectionConfiguration(block, "quiet"))) {
                // the parser is null when the locale files could not be loaded;
                // the protection is already saved, so a throw here skipped the
                // POST_REGISTRATION event (the modules that log a registration
                // never saw this one)
                MessageParser parser = lwc.getPlugin().getMessageParser();
                String typeName = parser == null ? null : parser.parseMessage(autoRegisterType.toLowerCase(Locale.ROOT));

                if (typeName == null) {
                    typeName = StringUtil.capitalizeFirstLetter(autoRegisterType.toLowerCase(Locale.ROOT));
                }

                lwc.sendLocale(player, "protection.onplace.create.finalize", "type", typeName, "block", LWC.materialToString(block));
            }

            lwc.getModuleLoader().dispatchEvent(new LWCProtectionRegistrationPostEvent(protection));
        } catch (Exception e) {
            lwc.reportInternalError(player, "PLAYER_INTERACT", block, e);
        }
    }

    /**
     * Load and process the configuration
     */
    public void loadAndProcessConfig() {
        blacklistedBlocks.clear();

        List<String> ids = LWC.getInstance().getConfiguration().getStringList("optional.blacklistedBlocks", new ArrayList<String>());

        for (String sId : ids) {
            if (sId == null || sId.trim().isEmpty()) {
                continue;
            }

            String[] idParts = sId.trim().split(":");

            int id;
            int data = 0;

            // A typo in core.yml ("166c", "" or "166:abc") used to throw out of
            // this constructor. The listener is built from onEnable(), so one bad
            // entry in a list the server owner edits by hand disabled the whole
            // plugin with "Error occurred while enabling LWC".
            try {
                id = Integer.parseInt(idParts[0].trim());

                if (idParts.length > 1) {
                    data = Integer.parseInt(idParts[1].trim());
                }
            } catch (NumberFormatException e) {
                LWC.getInstance().log("Ignoring optional.blacklistedBlocks entry \"" + sId + "\": not a block id");
                continue;
            }

            if (data == 0) {
                blacklistedBlocks.add(id);
            } else {
                blacklistedBlocks.add(hashCode(id, data));
            }
        }
    }

    /**
     * Get the hashcode of two integers
     *
     * @param int1
     * @param int2
     * @return
     */
    private int hashCode(int int1, int int2) {
        int hash = int1 * 17;
        hash *= 37 + int2;
        return hash;
    }

}
