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

package com.griefcraft.lwc;

import com.griefcraft.cache.ProtectionCache;
import com.griefcraft.integration.ICurrency;
import com.griefcraft.integration.IPermissions;
import com.griefcraft.integration.currency.BOSECurrency;
import com.griefcraft.integration.currency.EssentialsCurrency;
import com.griefcraft.integration.currency.NoCurrency;
import com.griefcraft.integration.currency.VaultCurrency;
import com.griefcraft.integration.currency.iConomyCurrency;
import com.griefcraft.integration.permissions.PEXPermissions;
import com.griefcraft.integration.permissions.SuperPermsPermissions;
import com.griefcraft.integration.permissions.VaultPermissions;
import com.griefcraft.integration.permissions.bPermissions;
import com.griefcraft.io.BackupManager;
import com.griefcraft.listeners.LWCMCPCSupport;
import com.griefcraft.migration.ConfigPost300;
import com.griefcraft.migration.MySQLPost200;
import com.griefcraft.model.Flag;
import com.griefcraft.model.History;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.model.Permission;
import com.griefcraft.model.Protection;
import com.griefcraft.modules.admin.AdminBackup;
import com.griefcraft.modules.admin.AdminCache;
import com.griefcraft.modules.admin.AdminCleanup;
import com.griefcraft.modules.admin.AdminClear;
import com.griefcraft.modules.admin.AdminDebug;
import com.griefcraft.modules.admin.AdminDump;
import com.griefcraft.modules.admin.AdminExpire;
import com.griefcraft.modules.admin.AdminFind;
import com.griefcraft.modules.admin.AdminFlush;
import com.griefcraft.modules.admin.AdminForceOwner;
import com.griefcraft.modules.admin.AdminLocale;
import com.griefcraft.modules.admin.AdminPurge;
import com.griefcraft.modules.admin.AdminPurgeBanned;
import com.griefcraft.modules.admin.AdminQuery;
import com.griefcraft.modules.admin.AdminRebuild;
import com.griefcraft.modules.admin.AdminReload;
import com.griefcraft.modules.admin.AdminRemove;
import com.griefcraft.modules.admin.AdminReport;
import com.griefcraft.modules.admin.AdminVersion;
import com.griefcraft.modules.admin.AdminView;
import com.griefcraft.modules.admin.BaseAdminModule;
import com.griefcraft.modules.confirm.ConfirmModule;
import com.griefcraft.modules.create.CreateModule;
import com.griefcraft.modules.credits.CreditsModule;
import com.griefcraft.modules.debug.DebugModule;
import com.griefcraft.modules.destroy.DestroyModule;
import com.griefcraft.modules.doors.DoorsModule;
import com.griefcraft.modules.fix.FixModule;
import com.griefcraft.modules.flag.BaseFlagModule;
import com.griefcraft.modules.flag.MagnetModule;
import com.griefcraft.modules.free.FreeModule;
import com.griefcraft.modules.history.HistoryModule;
import com.griefcraft.modules.info.InfoModule;
import com.griefcraft.modules.limits.LimitsModule;
import com.griefcraft.modules.limits.LimitsV2;
import com.griefcraft.modules.modes.BaseModeModule;
import com.griefcraft.modules.modes.DropTransferModule;
import com.griefcraft.modules.modes.NoSpamModule;
import com.griefcraft.modules.modes.PersistModule;
import com.griefcraft.modules.modify.ModifyModule;
import com.griefcraft.modules.owners.OwnersModule;
import com.griefcraft.modules.pluginsupport.Towny;
import com.griefcraft.modules.pluginsupport.WorldGuard;
import com.griefcraft.modules.redstone.RedstoneModule;
import com.griefcraft.modules.setup.BaseSetupModule;
import com.griefcraft.modules.setup.DatabaseSetupModule;
import com.griefcraft.modules.setup.LimitsSetup;
import com.griefcraft.modules.unlock.UnlockModule;
import com.griefcraft.scripting.Module;
import com.griefcraft.scripting.ModuleException;
import com.griefcraft.scripting.ModuleLoader;
import com.griefcraft.scripting.event.LWCAccessEvent;
import com.griefcraft.scripting.event.LWCReloadEvent;
import com.griefcraft.scripting.event.LWCSendLocaleEvent;
import com.griefcraft.sql.Database;
import com.griefcraft.sql.PhysDB;
import com.griefcraft.util.AuthGate;
import com.griefcraft.util.Colors;
import com.griefcraft.util.DatabaseThread;
import com.griefcraft.util.ProtectableEntities;
import com.griefcraft.util.ProtectionConfigurationCache;
import com.griefcraft.util.ProtectionFinder;
import com.griefcraft.util.Statistics;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.UUIDRegistry;
import com.griefcraft.util.config.Configuration;
import com.griefcraft.util.locale.ServerLanguage;
import com.griefcraft.util.matchers.DoubleChestMatcher;
import org.apache.commons.lang.StringUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class LWC {

    /**
     * If LWC is currently enabled
     */
    public static boolean ENABLED = false;

    /**
     * The current instance of LWC
     */
    private static LWC instance;

    /**
     * Core LWC configuration
     */
    private Configuration configuration;

    /**
     * The module loader
     */
    private final ModuleLoader moduleLoader;

    /**
     * The manager of backups
     */
    private final BackupManager backupManager;

    /**
     * The protection cache
     */
    private final ProtectionCache protectionCache;

    /**
     * Physical database instance
     */
    private PhysDB physicalDatabase;

    /**
     * Plugin instance
     */
    private LWCPlugin plugin;

    /**
     * Updates to the database that can be ran on a seperate thread
     */
    private DatabaseThread databaseThread;

    /**
     * The permissions handler.
     * <p/>
     * SuperPerms is the interface Bukkit itself provides, so it is always a
     * usable answer - and never null. It used to be null until load() reached
     * the permissions section, which is a window several methods run in (the
     * wrapped-player helpers, /lwc admin report, a module that asks for the
     * groups while LWC is still starting).
     */
    private IPermissions permissions = new SuperPermsPermissions();

    /**
     * The currency handler.
     * <p/>
     * Initialised to "no currency" rather than left null: the modules that read
     * it ({@code /lwc history}, the economy module, {@code /lwc admin report})
     * can run while {@link #load()} has not reached the currency section yet,
     * and every one of them dereferenced the null it used to get. The real
     * handler is still chosen in load().
     */
    private ICurrency currency = new NoCurrency();

    /**
     * Protection configuration cache
     */
    // Read and written from the main thread and from the async admin cleanup
    // task, which asks isProtectable() for every protection it walks. A plain
    // HashMap corrupted by concurrent access answers null (or loops in resize),
    // and the caller then treats a block as unconfigurable - the cleanup deletes
    // protections it cannot classify.
    private final ProtectionConfigurationCache protectionConfigurationCache = new ProtectionConfigurationCache();

    /**
     * Worlds (lower case names) where LWC is switched off entirely
     */
    private final Set<String> excludedWorlds = new HashSet<String>();

    /**
     * Whether protections require the player to be logged in (see AuthGate)
     */
    private boolean requireLogin = true;

    public LWC(LWCPlugin plugin) {
        this.plugin = plugin;
        LWC.instance = this;
        configuration = Configuration.load("core.yml");
        loadExcludedWorlds();
        protectionCache = new ProtectionCache(this);
        backupManager = new BackupManager();
        moduleLoader = new ModuleLoader(this);
    }

    /**
     * Get the currently loaded LWC instance
     *
     * @return
     */
    public static LWC getInstance() {
        return instance;
    }

    /**
     * Get a string representation of a block type
     *
     * @param id
     * @return
     */
    public static String materialToString(int id) {
        Material material = Material.getMaterial(id);

        if (material == null) {
            // modded block: there is no vanilla name, but the id is what the
            // server owner puts in core.yml, so show that instead of an empty
            // string (#653: "/cinfo begins to not work" on modded servers)
            return "ID " + id;
        }

        return materialToString(material);
    }

    /**
     * Get a string representation of a block material
     *
     * @param material
     * @return
     */
    public static String materialToString(Material material) {
        if (material != null) {
            String materialName = normalizeMaterialName(material);

            // attempt to match the locale. The parser is null when the locale
            // files could not be loaded, and this helper is called from error
            // reporting itself - it must not throw.
            MessageParser parser = LWC.getInstance().getPlugin().getMessageParser();
            String locale = parser == null ? null : parser.parseMessage(materialName.toLowerCase(Locale.ROOT));

            // if it starts with UNKNOWN_LOCALE, use the default material name
            if (locale == null) {
                locale = materialName;
            }

            return StringUtil.capitalizeFirstLetter(locale);
        }

        return "";
    }

    /**
     * Keys that are looked up in <code>protections.blocks.&lt;key&gt;.&lt;node&gt;</code>
     * for a block, in the order they are tried.
     * <p/>
     * A block added by a mod has no <code>Material</code> (CraftBlock#getType()
     * returns null above the vanilla id range), so its numeric id is the only
     * key it can ever match. Keeping the id in the list unconditionally is what
     * makes such a block configurable, which is what #676, #748, #847 and #559
     * were asking for.
     *
     * @param material the material, or null for a modded block
     * @param blockId  the numeric block id
     * @param data     the data value, or -1 to omit the <code>id:data</code> keys
     * @return the keys to try, most specific first
     */
    public static List<String> configurationNames(Material material, int blockId, int data) {
        List<String> names = new ArrayList<String>();
        String materialName = normalizeMaterialName(material);

        // the name, if the block has one
        if (materialName != null) {
            names.add(materialName);

            if (data >= 0) {
                names.add(materialName + ":" + data);
            }
        }

        // the id always works, and for a modded block it is the only option
        names.add(blockId + "");

        if (data >= 0) {
            names.add(blockId + ":" + data);
        }

        if (materialName != null) {
            String materialString = material.toString().toLowerCase(Locale.ROOT);

            if (!materialName.equals(materialString)) {
                names.add(materialString);
            }
        }

        // the wildcards go last so a specific entry can override them
        names.add("*");
        names.add(blockId + ":*");

        return names;
    }

    /**
     * Normalize a name to a more readable & usable form.
     * <p/>
     * E.g sign_post/wall_sign = Sign, furnace/burning_furnace = Furnace,
     * iron_door_block = iron_door
     *
     * @param material
     * @return
     */
    public static String normalizeMaterialName(Material material) {
        if (material == null) {
            // block added by a mod: there is no name to normalise
            return null;
        }

        String name = StringUtils.replace(material.toString().toLowerCase(Locale.ROOT), "block", "");

        // some name normalizations. The value is compared in lower case, so the
        // spelling has to be decided on the way out - a localized "Sign" is what
        // lang/ keys are built from, and the old code set "Sign" and then
        // lower-cased it again, so the branch did nothing.
        if (name.contains("sign")) {
            name = "sign";
        }

        if (name.endsWith("_")) {
            name = name.substring(0, name.length() - 1);
        }

        // "_block" was stripped above, which turned FURNACE into "furnace" but
        // also made names such as "wooden_door" unaffected; keep the remainder
        // lower case because every language file keys on the lower-case name
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Restore the direction the block is facing for when 1.8 broke it.
     * <p/>
     * In 1.7.10 the chest data byte is already correct and its low two bits are
     * not the facing at all (1 = NORTH, 2 = SOUTH, 3 = WEST, 4 = EAST), so the
     * whole routine is a 1.8+ only workaround and must not run on 1.7 servers.
     *
     * @param block
     */
    public void adjustChestDirection(Block block, BlockFace face) {
        if (block.getType() != Material.CHEST) {
            return;
        }

        // nothing to fix on 1.7.10, applying the 1.8 mapping here would rewrite
        // the chest data byte to an invalid value
        if (getApiVersion() < 8) {
            return;
        }

        // Is there a double chest?
        Block doubleChest = findAdjacentDoubleChest(block);

        // Calculate the data byte to set
        byte data = 0;

        switch (face) {
            case NORTH:
                data = 4;
                break;

            case SOUTH:
                data = 5;
                break;

            case EAST:
                data = 2;
                break;

            case WEST:
                data = 3;
                break;
        }

        // set the data for both sides of the chest
        block.setData(data);

        if (doubleChest != null) {
            doubleChest.setData(data);
        }
    }

    /**
     * Look for a double chest adjacent to a chest
     *
     * @param block
     * @return
     */
    public Block findAdjacentDoubleChest(Block block) {
        // a modded block (or one in an unloaded chunk) has no Material, and
        // contains(null) makes a HashSet search dereference null if the set has
        // buckets - so answer "no double chest" instead of throwing out of a
        // block interaction
        if (block == null || block.getType() == null || !DoubleChestMatcher.PROTECTABLES_CHESTS.contains(block.getType())) {
            return null;
        }

        return findAdjacentBlock(block, block.getType());
    }

    /**
     * Check if a player has the ability to access a protection
     *
     * @param player
     * @param block
     * @return
     */
    public boolean canAccessProtection(Player player, Block block) {
        // a block in an unloaded chunk has no location to look up (and null
        // used to be dereferenced by the interaction handlers)
        if (block == null || block.getLocation() == null) {
            return true;
        }

        Protection protection = findProtection(block.getLocation());

        return protection != null && canAccessProtection(player, protection);
    }

    /**
     * Check if a player has the ability to access a protection
     *
     * @param player
     * @param x
     * @param y
     * @param z
     * @return
     */
    public boolean canAccessProtection(Player player, int x, int y, int z) {
        // no database (reload in progress, failed startup) means nothing is
        // known to be protected - reading it through the null handle threw
        if (physicalDatabase == null) {
            return false;
        }

        return canAccessProtection(player, physicalDatabase.loadProtection(player.getWorld().getName(), x, y, z));
    }

    /**
     * Check if a player has the ability to administrate a protection
     *
     * @param player
     * @param block
     * @return
     */
    public boolean canAdminProtection(Player player, Block block) {
        // Same guard as canAccessProtection(Player, Block) right above: a block
        // in an unloaded chunk has no location to look up, and the dereference
        // threw out of every caller. The answer here is "no" rather than the
        // "nothing is protected there, come in" of the access check - this
        // method decides whether to *change* a lock, and a block that cannot be
        // looked up is not evidence of anything to administer.
        if (block == null || block.getLocation() == null) {
            return false;
        }

        Protection protection = findProtection(block.getLocation());

        return protection != null && canAdminProtection(player, protection);
    }

    /**
     * Check if a player has the ability to administrate a protection
     *
     * @param player
     * @param protection
     * @return
     */
    public boolean canAdminProtection(Player player, Protection protection) {
        if (protection == null || player == null) {
            return true;
        }

        if (isAdmin(player)) {
            return true;
        }

        // Their access level
        Permission.Access access = Permission.Access.NONE;

        switch (protection.getType()) {
            case PUBLIC:
                if (protection.isOwner(player)) {
                    return true;
                }

                break;

            case PASSWORD:
                if (protection.isOwner(player) && wrapPlayer(player).getAccessibleProtections().contains(protection)) {
                    return true;
                }

                break;

            case PRIVATE:
            case DONATION:
                if (protection.isOwner(player)) {
                    return true;
                }

                if (protection.getAccess(player.getUniqueId().toString(), Permission.Type.PLAYER) == Permission.Access.ADMIN) {
                    return true;
                }

                if (protection.getAccess(player.getName(), Permission.Type.PLAYER) == Permission.Access.ADMIN) {
                    return true;
                }

                for (String groupName : permissions.getGroups(player)) {
                    if (protection.getAccess(groupName, Permission.Type.GROUP) == Permission.Access.ADMIN) {
                        return true;
                    }
                }

                break;
        }

        // call the canAccessProtection hook
        LWCAccessEvent event = new LWCAccessEvent(player, protection, access);
        moduleLoader.dispatchEvent(event);

        return event.getAccess() == Permission.Access.ADMIN;
    }

    /**
     * Deposit items into an inventory chest
     * Works with double chests.
     *
     * @param block
     * @param itemStack
     * @return remaining items (if any)
     */
    public Map<Integer, ItemStack> depositItems(Block block, ItemStack itemStack) {
        BlockState blockState;
        Map<Integer, ItemStack> empty = new HashMap<Integer, ItemStack>();

        // Callers use the result immediately (remaining.size()), and
        // DropTransferModule does not guard it at all, so a non-container
        // block used to throw a NullPointerException there (#478).
        //
        // An empty map means "the whole stack was stored" and the caller
        // removes the dropped item, so a block that is not there at all has to
        // report the stack as remaining - otherwise it is deleted.
        if (block == null) {
            return unstoredItems(itemStack);
        }

        if ((blockState = block.getState()) != null && (blockState instanceof InventoryHolder)) {
            Block doubleChestBlock = null;
            InventoryHolder holder = (InventoryHolder) blockState;

            if (DoubleChestMatcher.PROTECTABLES_CHESTS.contains(block.getType())) {
                doubleChestBlock = findAdjacentDoubleChest(block);
            } else if (block.getType() == Material.FURNACE || block.getType() == Material.BURNING_FURNACE) {
                Inventory inventory = holder.getInventory();

                if (inventory.getItem(0) != null && inventory.getItem(1) != null) {
                    if (inventory.getItem(0).getType() == itemStack.getType()
                            && inventory.getItem(0).getData().getData() == itemStack.getData().getData()
                            && inventory.getItem(0).getMaxStackSize() >= (inventory.getItem(0).getAmount() + itemStack.getAmount())) {
                        // ItemStack fits on Slot 0
                    } else if (inventory.getItem(1).getType() == itemStack.getType()
                            && inventory.getItem(1).getData().getData() == itemStack.getData().getData()
                            && inventory.getItem(1).getMaxStackSize() >= (inventory.getItem(1).getAmount() + itemStack.getAmount())) {
                        // ItemStack fits on Slot 1
                    } else {
                        // The furnace cannot take this stack. This used to
                        // return null, and DropTransferModule calls
                        // remaining.size() straight away (#478). An empty map
                        // would mean "stored", so report the stack as left over
                        // (MagnetModule then simply keeps the item on the ground,
                        // DropTransferModule gives it back to the player).
                        return unstoredItems(itemStack);
                    }
                }
            }

            if (itemStack.getAmount() <= 0) {
                return new HashMap<Integer, ItemStack>();
            }

            Map<Integer, ItemStack> remaining = holder.getInventory().addItem(itemStack);

            // we have remainders, deal with it
            if (remaining.size() > 0) {
                // The other half has to be offered *every* leftover, not just
                // the first entry. addItem() answers one entry per stack it
                // could not store - a stack bigger than one slot next to a
                // nearly full first half leaves several - and the old code took
                // remaining.keySet().iterator().next() and then overwrote
                // `remaining` with the answer of the second half, so the rest of
                // the list disappeared. When the second half then stored its
                // single stack, the answer was empty, which reads as "everything
                // was stored": DropTransferModule removed the dropped item and
                // the remaining stacks were destroyed.
                if (doubleChestBlock != null) {
                    remaining = depositIntoOtherHalf(doubleChestBlock, remaining);
                }

                // recheck remaining in the event of double chest being used
                if (remaining.size() > 0) {
                    return remaining;
                }
            }

            return new HashMap<Integer, ItemStack>();
        }

        // Not a container at all (a door, a sign, or a block that used to be a
        // chest). The old code fell through to the empty map below, which reads
        // as "every item was deposited": DropTransferModule then removed the
        // dropped item, so the stack was simply deleted. Report the whole stack
        // as remaining instead, so the caller gives it back to the player.
        return unstoredItems(itemStack);
    }

    /**
     * Offer every leftover stack of the first half of a double chest to the
     * other half.
     * <p/>
     * Split out of {@link #depositItems(Block, ItemStack)} so the rule can be
     * checked without a server, and because it is where the stacks used to be
     * lost: only the first entry of <code>remaining</code> was passed on.
     *
     * @param otherHalf the other half of the chest
     * @param remaining the leftovers of the first half
     * @return what the other half could not take
     */
    static Map<Integer, ItemStack> depositIntoOtherHalf(Block otherHalf, Map<Integer, ItemStack> remaining) {
        if (otherHalf == null || remaining == null || remaining.isEmpty()) {
            return remaining;
        }

        // the other half may have been replaced by something that is not a
        // container since the protection was made; the cast used to throw
        // ClassCastException out of a drop transfer
        BlockState otherState = otherHalf.getState();

        if (!(otherState instanceof InventoryHolder)) {
            // not a container any more: everything is still left over
            return remaining;
        }

        ItemStack[] leftovers = remaining.values().toArray(new ItemStack[remaining.size()]);

        return ((InventoryHolder) otherState).getInventory().addItem(leftovers);
    }

    /**
     * The "nothing was stored" answer of {@link #depositItems(Block, ItemStack)}.
     * <p/>
     * Split out so the rule can be checked without a server: an empty map is
     * read by every caller as "the whole stack went in", and the drop transfer
     * then removes the item from the world.
     *
     * @param itemStack the stack that was offered to the block
     * @return a map holding that entire stack
     */
    static Map<Integer, ItemStack> unstoredItems(ItemStack itemStack) {
        Map<Integer, ItemStack> notStored = new HashMap<Integer, ItemStack>();
        notStored.put(0, itemStack);

        return notStored;
    }

    /**
     * Find a block that is adjacent to another block given a Material
     *
     * @param block
     * @param material
     * @param ignore
     * @return
     */
    public Block findAdjacentBlock(Block block, Material material, Block... ignore) {
        BlockFace[] faces = new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
        List<Block> ignoreList = Arrays.asList(ignore);

        for (BlockFace face : faces) {
            Block adjacentBlock = block.getRelative(face);

            // an adjacent block at the world edge can be null
            if (adjacentBlock == null) {
                continue;
            }

            if (adjacentBlock.getType() == material && !ignoreList.contains(adjacentBlock)) {
                return adjacentBlock;
            }
        }

        return null;
    }

    /**
     * Find a block that is adjacent to another block on any of the block's 6 sides given a Material
     *
     * @param block
     * @param material
     * @param ignore
     * @return
     */
    public Block findAdjacentBlockOnAllSides(Block block, Material material, Block... ignore) {
        BlockFace[] faces = new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN};
        List<Block> ignoreList = Arrays.asList(ignore);

        for (BlockFace face : faces) {
            Block adjacentBlock = block.getRelative(face);

            // an adjacent block at the world edge can be null
            if (adjacentBlock == null) {
                continue;
            }

            if (adjacentBlock.getType() == material && !ignoreList.contains(adjacentBlock)) {
                return adjacentBlock;
            }
        }

        return null;
    }

    /**
     * Find a protection that is adjacent to another block on any of the block's 6 sides
     *
     * @param block
     * @param ignore
     * @return
     */
    public List<Protection> findAdjacentProtectionsOnAllSides(Block block, Block... ignore) {
        BlockFace[] faces = new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN};
        List<Block> ignoreList = Arrays.asList(ignore);
        List<Protection> found = new ArrayList<Protection>();

        for (BlockFace face : faces) {
            Protection protection;
            Block adjacentBlock = block.getRelative(face);

            // an adjacent block at the world edge can be null
            if (adjacentBlock == null) {
                continue;
            }

            // ignoreList holds Blocks; comparing it with a Location made every
            // entry useless, so the ignore argument was never honoured (found by
            // the -Xlint:all pass: "Unlikely argument type Location for
            // contains(Object) on a Collection<Block>").
            if (!ignoreList.contains(adjacentBlock) && (protection = findProtection(adjacentBlock.getLocation())) != null) {
                found.add(protection);
            }
        }

        return found;
    }

    /**
     * Free some memory (LWC was disabled)
     */
    public void destruct() {
        // destroy the modules
        moduleLoader.shutdown();

        // the thread is checked before it is used: load() can fail before it is
        // created (a database that cannot be opened), and destruct() is then
        // still called from onDisable() - the size() dereference turned the
        // shutdown into a NullPointerException and left the database open.
        if (databaseThread != null) {
            log("Flushing protection updates (" + databaseThread.size() + ")");

            databaseThread.stop();
            databaseThread = null;
        }

        if (physicalDatabase != null) {
            physicalDatabase.dispose();
        }

        physicalDatabase = null;
    }

    /**
     * Log a string
     *
     * @param str
     */
    public void log(String str) {
        plugin.getLogger().info(str);
    }

    /**
     * Log a line the admin has to act on.
     * <p/>
     * {@link #log(String)} writes at INFO, which is the level of ordinary
     * progress output ("Flushing protection updates (3)"). A notice that says a
     * newer release exists is something to act on, and on a console with a
     * level filter (or an admin scrolling the tail) INFO is what gets lost
     * first; it is also the level that does not stand out in the log at all.
     * The update notice goes through here, i.e. as WARN.
     *
     * @param str
     */
    public void warn(String str) {
        plugin.getLogger().warning(str);
    }

    /**
     * Report an internal error with enough context to act on it.
     * <p/>
     * The old pattern was a bare <code>e.printStackTrace()</code> plus the
     * message "Notify an admin immediately", which tells the admin nothing:
     * no block, no world, no coordinates, no player. Roughly thirty upstream
     * reports were unactionable for exactly this reason (see docs/issues.md,
     * the "no reproducible defect" bucket).
     *
     * @param player the player who triggered it, may be null
     * @param where  short identifier of the code path, e.g. PLAYER_INTERACT
     * @param block  the block involved, may be null
     * @param error  the exception that was caught
     */
    public void reportInternalError(Player player, String where, Block block, Throwable error) {
        StringBuilder context = new StringBuilder();
        context.append("[").append(where).append("] ");

        if (player != null) {
            context.append("player=").append(player.getName()).append(" ");
        }

        if (block != null) {
            context.append("block=").append(materialToString(block));
            context.append(" id=").append(block.getTypeId());

            try {
                context.append(" at ").append(block.getWorld().getName()).append(" ");
                context.append(block.getX()).append(",").append(block.getY()).append(",").append(block.getZ());
            } catch (Exception ignored) {
                // a broken/invalid block must not break reporting
            }

            context.append(" ");
        }

        context.append("LWC ").append(LWCInfo.FULL_VERSION);

        plugin.getLogger().severe(context.toString());

        if (error != null) {
            plugin.getLogger().severe(error.toString());

            for (StackTraceElement element : error.getStackTrace()) {
                plugin.getLogger().severe("    at " + element);
            }
        }

        if (player != null) {
            sendLocale(player, "protection.internalerror", "id", where);
        }
    }

    /**
     * Encrypt a string using SHA1
     *
     * @param text
     * @return
     */
    public String encrypt(String text) {
        return StringUtil.encrypt(text);
    }

    /**
     * Enforce access to a protected block
     *
     * @param player
     * @param protection
     * @param block
     * @return true if the player was granted access
     */
    public boolean enforceAccess(Player player, Protection protection, Block block, boolean hasAccess) {
        MessageParser parser = plugin.getMessageParser();

        if (block == null || protection == null) {
            return true;
        }

        // support for old protection dbs that do not contain the block id
        if (block != null && (protection.getBlockId() <= 0 && block.getTypeId() != protection.getBlockId())) {
            protection.setBlockId(block.getTypeId());
            protection.save();
        }

        // multi-world, update old protections
        if (block != null && (protection.getWorld() == null || !block.getWorld().getName().equals(protection.getWorld()))) {
            protection.setWorld(block.getWorld().getName());
            protection.save();
        }

        // update timestamp
        if (hasAccess) {
            long timestamp = System.currentTimeMillis() / 1000L;

            // check that they aren't an admin and if they are, they need to be the owner of the protection or have access through /cmodify
            if (protection.isOwner(player) || protection.getAccess(player.getName(), Permission.Type.PLAYER) != Permission.Access.NONE) {
                protection.setLastAccessed(timestamp);
                protection.save();
            }
        }

        boolean permShowNotices = hasPermission(player, "lwc.shownotices");
        if ((permShowNotices && configuration.getBoolean("core.showNotices", true))
                && !Boolean.parseBoolean(resolveProtectionConfiguration(block, "quiet"))) {
            boolean isOwner = protection.isOwner(player);
            boolean showMyNotices = configuration.getBoolean("core.showMyNotices", true);

            if (!isOwner || (isOwner && (showMyNotices || permShowNotices))) {
                String owner;

                // replace your username with "you" if you own the protection
                if (protection.isRealOwner(player)) {
                    owner = parser == null ? "you" : parser.parseMessage("you");
                } else {
                    owner = protection.getFormattedOwnerPlayerName();
                }

                String blockName = materialToString(block);
                // the parser is null when the locale files could not be loaded
                // (loadLocales() logs and returns), and this notice is sent from
                // every interaction: the dereference turned a server without
                // locales into a stream of module exceptions
                String protectionTypeToString = parser == null ? null : parser.parseMessage(protection.typeToString().toLowerCase(Locale.ROOT));

                if (protectionTypeToString == null) {
                    protectionTypeToString = "Unknown";
                }

                if (parser == null || parser.parseMessage("protection." + blockName.toLowerCase(Locale.ROOT) + ".notice.protected") != null) {
                    sendLocale(player, "protection." + blockName.toLowerCase(Locale.ROOT) + ".notice.protected", "type", protectionTypeToString, "block", blockName, "owner", owner);
                } else {
                    sendLocale(player, "protection.general.notice.protected", "type", protectionTypeToString, "block", blockName, "owner", owner);
                }
            }
        }

        if (!hasAccess) {
            // Say the real reason: "this is locked" is confusing for a player
            // who simply has not run /login yet (#714, #805, #660).
            if (isLoginMissing(player)) {
                sendLocale(player, "protection.notauthenticated");
                return false;
            }

            Protection.Type type = protection.getType();

            if (type == Protection.Type.PASSWORD) {
                sendLocale(player, "protection.general.locked.password", "block", materialToString(block), "owner", protection.getOwner());
            } else if (type == Protection.Type.PRIVATE || type == Protection.Type.DONATION) {
                sendLocale(player, "protection.general.locked.private", "block", materialToString(block), "owner", protection.getOwner());
            }
        }

        return hasAccess;
    }

    /**
     * Check if a player has the ability to access a protection
     *
     * @param player
     * @param protection
     * @return
     */
    public boolean canAccessProtection(Player player, Protection protection) {
        if (protection == null || player == null) {
            return true;
        }

        if (isAdmin(player)) {
            return true;
        }

        // Someone who has not logged in yet is not the player they claim to be,
        // so none of their rights (owner, password, item keys) mean anything
        // yet. Without this a password protection could be opened through an
        // account that is still sitting on the login prompt (#714, #805, #660).
        if (isLoginMissing(player)) {
            return false;
        }

        if (isMod(player)) {
            Player protectionOwner = protection.getBukkitOwner();

            if (protectionOwner == null) {
                return true;
            }

            if (!isAdmin(protectionOwner)) {
                return true;
            }
        }

        // Their access level
        Permission.Access access = Permission.Access.NONE;

        switch (protection.getType()) {
            case PUBLIC:
            case DONATION:
                return true;

            case PASSWORD:
                if (wrapPlayer(player).getAccessibleProtections().contains(protection)) {
                    return true;
                }

                break;

            case PRIVATE:
                if (protection.isOwner(player)) {
                    return true;
                }

                if (protection.getAccess(player.getUniqueId().toString(), Permission.Type.PLAYER).ordinal() >= Permission.Access.PLAYER.ordinal()) {
                    return true;
                }

                // getAccess() dereferences the name; on 1.7.10 a player can
                // briefly have none right after joining
                if (player.getName() != null && protection.getAccess(player.getName(), Permission.Type.PLAYER).ordinal() >= Permission.Access.PLAYER.ordinal()) {
                    return true;
                }

                // Check for item keys
                for (Permission permission : protection.getPermissions()) {
                    if (permission.getType() != Permission.Type.ITEM) {
                        continue;
                    }

                    // Get the item they need to have. /cmodify accepts anything
                    // after "item:", so a typo like "item:diamond" used to throw
                    // NumberFormatException from inside the access check - the
                    // player saw an internal error and the protection refused to
                    // open even for its owner.
                    int item;

                    try {
                        item = Integer.parseInt(permission.getName().trim());
                    } catch (NumberFormatException notAnItem) {
                        continue;
                    }

                    // Are they wielding it? An empty hand has no item
                    if (player.getItemInHand() != null && player.getItemInHand().getTypeId() == item) {
                        return true;
                    }
                }

                for (String groupName : permissions.getGroups(player)) {
                    if (protection.getAccess(groupName, Permission.Type.GROUP).ordinal() >= Permission.Access.PLAYER.ordinal()) {
                        return true;
                    }
                }

                break;
        }

        // call the canAccessProtection hook
        LWCAccessEvent event = new LWCAccessEvent(player, protection, access);
        moduleLoader.dispatchEvent(event);

        return event.getAccess() == Permission.Access.PLAYER || event.getAccess() == Permission.Access.ADMIN;
    }

    /**
     * Check if a player can do mod functions on LWC
     *
     * @param player the player to check
     * @return true if the player is an LWC mod
     */
    public boolean isMod(Player player) {
        return hasPermission(player, "lwc.mod");
    }

    /**
     * The Bukkit player behind a command sender, if there is one.
     * <p/>
     * {@link com.griefcraft.model.LWCPlayer} wraps a player but implements
     * CommandSender, not Player. Every permission helper below answers "yes"
     * for a sender that is not a Player (that is how the console is handled), so
     * handing one the wrapped object turned every check into "allowed": a normal
     * player could remove restricted flags (/lwc flag magnet on) and any
     * protection from /lwc -r, because isAdmin(lwcPlayer) and the permission
     * check both answered true. Unwrap it here.
     *
     * @param sender
     * @return the player, or null for the console and other senders
     */
    public Player getBukkitPlayer(CommandSender sender) {
        if (sender instanceof Player) {
            return (Player) sender;
        }

        if (sender instanceof com.griefcraft.model.LWCPlayer) {
            return ((com.griefcraft.model.LWCPlayer) sender).getBukkitPlayer();
        }

        return null;
    }

    /**
     * Check if a player can do admin functions on LWC
     *
     * @param player the player to check
     * @return true if the player is an LWC admin
     */
    public boolean isAdmin(Player player) {
        if (player.isOp()) {
            if (configuration.getBoolean("core.opIsLWCAdmin", true)) {
                return true;
            }
        }

        return hasPermission(player, "lwc.admin");
    }

    /**
     * Check if a player has a permissions node
     *
     * @param player
     * @param node
     * @return
     */
    public boolean hasPermission(Player player, String node) {
        try {
            return player.hasPermission(node);
        } catch (NoSuchMethodError e) {
            // their server does not support Superperms..
            return !node.contains("admin") && !node.contains("mod");
        }
    }

    /**
     * Create an LWCPlayer object for a player
     *
     * @param sender
     * @return
     */
    public LWCPlayer wrapPlayer(CommandSender sender) {
        if (sender instanceof LWCPlayer) {
            return (LWCPlayer) sender;
        }

        if (!(sender instanceof Player)) {
            return null;
        }

        return LWCPlayer.getPlayer((Player) sender);
    }

    /**
     * Find a player in the given ranges
     *
     * @param minX
     * @param maxX
     * @param minY
     * @param maxY
     * @param minZ
     * @param maxZ
     * @return
     */
    public Player findPlayer(int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        return findPlayer(null, minX, maxX, minY, maxY, minZ, maxZ);
    }

    /**
     * Find an online player inside a box of block coordinates in one world.
     * <p/>
     * The world matters: the box is compared against raw block coordinates, so
     * without it a player standing at the same coordinates in another world was
     * a match. RedstoneModule asked this to find who was standing on a pressure
     * plate, and the access of a player in a completely different world then
     * decided whether the plate fired.
     *
     * @param world the world to look in, or null for any world
     * @param minX  the lower X bound, inclusive
     * @param maxX  the upper X bound, inclusive
     * @param minY  the lower Y bound, inclusive
     * @param maxY  the upper Y bound, inclusive
     * @param minZ  the lower Z bound, inclusive
     * @param maxZ  the upper Z bound, inclusive
     * @return a matching player, or null
     */
    public Player findPlayer(World world, int minX, int maxX, int minY, int maxY, int minZ, int maxZ) {
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            Location location = player.getLocation();

            // a different world has no relation to these coordinates at all
            if (world != null && !world.equals(location.getWorld())) {
                continue;
            }

            int plrX = location.getBlockX();
            int plrY = location.getBlockY();
            int plrZ = location.getBlockZ();

            // simple check of the ranges
            if (plrX >= minX && plrX <= maxX && plrY >= minY && plrY <= maxY && plrZ >= minZ && plrZ <= maxZ) {
                return player;
            }
        }

        return null;
    }

    /**
     * Send a locale to a player or console
     *
     * @param sender
     * @param key
     * @param args
     */
    public void sendLocale(CommandSender sender, String key, Object... args) {
        String[] message; // The message to send to the player
        MessageParser parser = plugin.getMessageParser();

        // loadLocales() answers without a parser when the jar cannot be read
        // (the IOException branch logs and returns), and every command then went
        // straight into a NullPointerException inside the message parser
        if (parser == null) {
            if (sender != null) {
                sender.sendMessage(Colors.Red + "LWC: " + Colors.White + "the locale files could not be loaded, see the server log.");
            }

            return;
        }

        String parsed = parser.parseMessage(key, args);

        if (parsed == null) {
            return; // Nothing to send
        }

        // message = parsed.split("\\n");
        message = StringUtils.split(parsed, '\n');

        // broadcast an event if they are a player
        if (sender instanceof Player) {
            LWCSendLocaleEvent evt = new LWCSendLocaleEvent((Player) sender, key);
            moduleLoader.dispatchEvent(evt);

            // did they cancel it?
            if (evt.isCancelled()) {
                return;
            }
        }

        if (message == null) {
            sender.sendMessage(Colors.Red + "LWC: " + Colors.White + "Undefined locale: \"" + Colors.Gray + key + Colors.White + "\"");
            return;
        }

        if (message.length > 0 && message[0].equalsIgnoreCase("null")) {
            return;
        }

        // Send the message!
        // sender.sendMessage(message);
        for (String line : message) {
            sender.sendMessage(line);
        }
    }

    /**
     * Get a string representation of a block's material
     *
     * @param block
     * @return
     */
    public static String materialToString(Block block) {
        // callers hand in whatever the event carried, and a block that went away
        // between the lookup and the message (or a protection whose world is not
        // loaded, i.e. getBlock() == null) must not turn a message into an NPE
        if (block == null) {
            return "";
        }

        Material material = block.getType();

        // same as above: a block from a mod has no Material at all
        return material != null ? materialToString(material) : materialToString(block.getTypeId());
    }

    /**
     * Fast remove all protections for a player. ~100k protections / second.
     *
     * @param sender
     * @param player
     * @param shouldRemoveBlocks
     * @return
     */
    public int fastRemoveProtectionsByPlayer(CommandSender sender, String player, boolean shouldRemoveBlocks) {
        if (physicalDatabase == null) {
            sender.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
            return 0;
        }

        // The where clause is built by string concatenation, so the name has to
        // be checked here, not only in the command that happens to call this
        // first: /lwc admin purgebanned feeds names straight from
        // banned-players.txt and never did that check.
        if (!isSafePlayerName(player)) {
            log("Refusing to purge protections for an unsafe player name: " + player);
            return 0;
        }

        // remove their protections first. Protections created by current builds
        // store the UUID, older ones store the name, so both spellings are
        // matched - otherwise the command removed nothing and still reported
        // success.
        String owner = UUIDRegistry.toStorageKey(player);
        String where;

        if (owner.equalsIgnoreCase(player)) {
            where = "Lower(owner) = Lower('" + player + "')";
        } else {
            where = "Lower(owner) = Lower('" + owner + "') OR Lower(owner) = Lower('" + player + "')";
        }

        int ret = fastRemoveProtections(sender, where, shouldRemoveBlocks);

        // invalid any history objects associated with the player
        physicalDatabase.invalidateHistory(player);

        return ret;
    }

    /**
     * Can this player name be put into a SQL string literal safely?
     * <p/>
     * Names come from commands and from <code>banned-players.txt</code>, and the
     * purge queries are built by concatenation. A quote in the name used to end
     * the literal and turn the rest of the line into SQL.
     *
     * @param player the name to check
     * @return true if the name contains nothing that can end a literal
     */
    public static boolean isSafePlayerName(String player) {
        if (player == null || player.trim().isEmpty()) {
            return false;
        }

        for (int i = 0; i < player.length(); i++) {
            char c = player.charAt(i);

            if (c == '\'' || c == '"' || c == '\\' || c == ';' || c == '\n' || c == '\r' || c == '\0') {
                return false;
            }
        }

        return true;
    }

    /**
     * Remove protections very quickly with raw SQL calls
     *
     * @param sender
     * @param where
     * @param shouldRemoveBlocks
     * @return
     */
    public int fastRemoveProtections(CommandSender sender, String where, boolean shouldRemoveBlocks) {
        // an admin purge right after "/lwc admin reload database" (or on a server
        // whose startup connect failed) used to die on the dereference below
        if (physicalDatabase == null || databaseThread == null) {
            sender.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
            return 0;
        }

        List<Integer> exemptedBlocks = configuration.getIntList("optional.exemptBlocks", new ArrayList<Integer>());
        List<Integer> toRemove = new LinkedList<Integer>();
        List<Block> removeBlocks = null;
        int completed = 0;
        int count = 0;

        // flush all changes to the database before working on the live database
        databaseThread.flush();

        if (shouldRemoveBlocks) {
            removeBlocks = new LinkedList<Block>();
        }

        if (where != null && !where.trim().isEmpty()) {
            where = " WHERE " + where.trim();
        }

        sender.sendMessage("Loading protections via STREAM mode");

        Statement resultStatement = null;
        ResultSet result = null;

        try {
            resultStatement = physicalDatabase.getConnection().createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);

            if (physicalDatabase.getType() == Database.Type.MySQL) {
                resultStatement.setFetchSize(Integer.MIN_VALUE);
            }

            String prefix = physicalDatabase.getPrefix();
            result = resultStatement.executeQuery("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections" + where);

            while (result.next()) {
                Protection protection = physicalDatabase.resolveProtection(result);

                // resolveProtection() answers null for a row it cannot read;
                // dereferencing it threw out of the purge loop (only
                // SQLException is caught below) and left the purge half done
                if (protection == null) {
                    continue;
                }

                World world = protection.getBukkitWorld();

                // An entity protection has no block to remove and no block to
                // check; purge is about stale blocks, so these are left alone.
                if (protection.isEntityProtection()) {
                    continue;
                }

                // check if the protection is exempt from being removed
                if (protection.hasFlag(Flag.Type.EXEMPTION) || exemptedBlocks.contains(protection.getBlockId())) {
                    continue;
                }

                // The old line printed "count / totalProtections", and the total
                // was the whole table - read before the WHERE clause was applied -
                // so "/lwc admin purge owner Notch" reported progress against
                // every protection in the database and the number never reached
                // its own total. How many rows the filter matches is not known
                // before the stream has been read to the end, so report what has
                // been visited instead of inventing a total.
                count++;

                if (count % 100000 == 0 || count == 1) {
                    sender.sendMessage(Colors.Red + "" + count + " protections scanned so far");
                }

                if (world == null) {
                    continue;
                }

                // remove the protection
                toRemove.add(protection.getId());

                // remove the block ?
                if (shouldRemoveBlocks) {
                    removeBlocks.add(protection.getBlock());
                }

                // Remove it from the cache if it's in there
                Protection cached = protectionCache.getProtection(protection.getCacheKey());
                if (cached != null) {
                    cached.removeCache();
                }

                completed++;
            }

            // Close the streaming cursor *before* the deletes: with
            // setFetchSize(Integer.MIN_VALUE) MySQL streams row by row on this
            // connection and refuses to execute another statement while the
            // result set is still open.
            closeQuietly(result, resultStatement);
            result = null;
            resultStatement = null;

            // flush all of the queries
            fullRemoveProtections(sender, toRemove);

            if (shouldRemoveBlocks) {
                removeBlocks(sender, removeBlocks);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            // The purge used to close these on the happy path only. A failure
            // half-way through a streaming SELECT left the cursor open on the
            // main connection, so the next purge could find MySQL still
            // streaming a result set.
            closeQuietly(result, resultStatement);
        }

        return completed;
    }

    /**
     * Close a streaming result set and its statement, ignoring failures.
     * <p/>
     * Both may be null: they are cleared after being closed on the normal path
     * so that the finally block does not close them twice.
     *
     * @param result    the result set, may be null
     * @param statement the statement, may be null
     */
    private static void closeQuietly(ResultSet result, Statement statement) {
        if (result != null) {
            try {
                result.close();
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }

        if (statement != null) {
            try {
                statement.close();
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * Push removal changes to the database
     *
     * @param sender
     * @param toRemove
     */
    private void fullRemoveProtections(CommandSender sender, List<Integer> toRemove) throws SQLException {
        StringBuilder deleteProtectionsQuery = new StringBuilder();
        StringBuilder deleteHistoryQuery = new StringBuilder();
        int total = toRemove.size();
        int count = 0;
        int processed = 0;

        // iterate over the items to remove
        Iterator<Integer> iter = toRemove.iterator();

        // the database prefix
        String prefix = getPhysicalDatabase().getPrefix();

        // create the statement to use
        Statement statement = getPhysicalDatabase().getConnection().createStatement();

        try {
            while (iter.hasNext()) {
                int protectionId = iter.next();

                if (count % 10000 == 0) {
                    deleteProtectionsQuery.append("DELETE FROM ").append(prefix).append("protections WHERE id IN (").append(protectionId);
                    deleteHistoryQuery.append("UPDATE ").append(prefix).append("history SET status = " + History.Status.INACTIVE.ordinal() + " WHERE protectionId IN(").append(protectionId);
                } else {
                    deleteProtectionsQuery.append(",").append(protectionId);
                    deleteHistoryQuery.append(",").append(protectionId);
                }

                count++;
                processed++;

                // per BATCH, not per id: the batch is what the DELETE removes,
                // and ids that were already gone (an overlapping /lwc admin
                // command, a second purge of the same list) keep the count
                // honest. The counter used to be decremented once per id before
                // the row was even deleted - it went negative on a repeated
                // command, and a negative count made hasAllProtectionsCached()
                // answer "everything is cached" with an empty cache, so locked
                // blocks reported no protection at all.
                if (count % 10000 == 0 || processed == total) {
                    deleteProtectionsQuery.append(")");
                    deleteHistoryQuery.append(")");

                    // history first, then the rows it belongs to. The other order
                    // was not atomic: when the UPDATE threw (a lost connection, a
                    // lock timeout) the DELETE had already been applied, so a purge
                    // that reported a failure had permanently removed the
                    // protections and left their history rows ACTIVE.
                    statement.executeUpdate(deleteHistoryQuery.toString());

                    int removed = statement.executeUpdate(deleteProtectionsQuery.toString());
                    deleteProtectionsQuery.setLength(0);
                    deleteHistoryQuery.setLength(0);

                    if (removed > 0) {
                        physicalDatabase.decrementProtectionCount(removed);
                    }

                    // the rows the DELETE actually removed, not the ids that were
                    // handed in: rows that were already gone (an overlapping admin
                    // command, a second purge of the same list) are not removed,
                    // and the old line counted them anyway
                    sender.sendMessage(Colors.Green + "REMOVED " + removed + " rows, "
                            + processed + " / " + total + " ids processed");
                    count = 0;
                }
            }
        } finally {
            // the statement was closed only on the happy path: a failing DELETE
            // (a lost connection half-way through a purge of thousands of rows)
            // threw out of here with it still open
            try {
                statement.close();
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * Remove a list of blocks from the world
     *
     * @param sender
     * @param blocks
     */
    private void removeBlocks(CommandSender sender, List<Block> blocks) {
        int count = 0;

        for (Block block : blocks) {
            if (block == null || !isProtectable(block)) {
                continue;
            }

            // possibility of a double chest
            if (DoubleChestMatcher.PROTECTABLES_CHESTS.contains(block.getType())) {
                Block doubleChest = findAdjacentDoubleChest(block);

                if (doubleChest != null) {
                    removeInventory(doubleChest);
                    doubleChest.setType(Material.AIR);
                }
            }

            // remove the inventory from the block if it has one
            removeInventory(block);

            // and now remove the block
            block.setType(Material.AIR);

            count++;
        }

        sender.sendMessage("Removed " + count + " blocks from the world");
    }

    /**
     * Remove the inventory from a block
     *
     * @param block
     */
    private void removeInventory(Block block) {
        if (block == null) {
            return;
        }

        if (!(block.getState() instanceof InventoryHolder)) {
            return;
        }

        InventoryHolder holder = (InventoryHolder) block.getState();
        holder.getInventory().clear();
    }

    /**
     * Compares two blocks if they are equal
     *
     * @param block
     * @param block2
     * @return
     */
    public boolean blockEquals(Block block, Block block2) {
        if (block == null || block2 == null) {
            return block == block2;
        }

        // Two blocks at the same coordinates in *different* worlds were equal:
        // a chest at 10/64/10 in the nether compared equal to the one in the
        // overworld. In LWCBlockListener that decides whether a destroyed double
        // chest's protection is moved to the surviving half, and in
        // ProtectionFinder#removeBlock which entry is dropped from the finder.
        return sameWorld(block.getWorld(), block2.getWorld())
                && block.getType() == block2.getType() && block.getX() == block2.getX() && block.getY() == block2.getY()
                && block.getZ() == block2.getZ() && block.getData() == block2.getData();
    }

    /**
     * Are these the same world?
     * <p/>
     * A world that cannot be resolved (unloaded, or a null handed in by a mock)
     * is treated as "same", which keeps the old, coordinate-only answer for the
     * cases where there is nothing to compare.
     *
     * @param world
     * @param other
     * @return TRUE if they are the same world
     */
    private static boolean sameWorld(World world, World other) {
        if (world == null || other == null) {
            return true;
        }

        return world.equals(other) || world.getName().equals(other.getName());
    }

    /**
     * Compares two blocks if they are equal
     *
     * @param block
     * @param block2
     * @return
     */
    public boolean blockEquals(BlockState block, BlockState block2) {
        if (block == null || block2 == null) {
            return block == block2;
        }

        return sameWorld(block.getWorld(), block2.getWorld())
                && block.getType() == block2.getType() && block.getX() == block2.getX() && block.getY() == block2.getY()
                && block.getZ() == block2.getZ() && block.getRawData() == block2.getRawData();
    }

    /**
     * Find a protection linked to the location
     *
     * @param location
     * @return
     */
    public Protection findProtection(Location location) {
        // Every interaction path calls this with whatever Bukkit handed it, and
        // a null location used to blow up inside cacheKey() as a bare
        // NullPointerException (the "PLAYER_INTERACT" crashes, #573, #556, #563).
        if (location == null) {
            return null;
        }

        String cacheKey = protectionCache.cacheKey(location);

        // cacheKey() answers null for a location whose world is already gone
        // (a block in a world that is being unloaded). The isKnownNull(null)
        // lookup was harmless, but the getBlock() fallback at the end is not:
        // it dereferences the world, so the NullPointerException came out of an
        // interaction handler instead of answering "no protection here".
        if (cacheKey == null) {
            return null;
        }

        if (protectionCache.isKnownNull(cacheKey)) {
            return null;
        }

        Protection protection = protectionCache.getProtection(cacheKey);

        return protection != null ? protection : findProtection(location.getBlock());
    }

    /**
     * Find the protection covering an entity, if there is one.
     * <p/>
     * Checked against the cache first: frames and paintings are interacted with
     * far more often than the database should be queried for.
     *
     * @param entity the entity
     * @return the protection, or null if the entity is not protected
     */
    public Protection findEntityProtection(Entity entity) {
        if (entity == null || !ProtectableEntities.isProtectable(entity)) {
            return null;
        }

        String uuid = entity.getUniqueId().toString();
        Protection cached = protectionCache.getProtectionByEntity(uuid);

        if (cached != null) {
            return cached;
        }

        if (physicalDatabase == null) {
            return null;
        }

        return physicalDatabase.loadEntityProtection(uuid);
    }

    /**
     * Find a protection linked to the block
     *
     * @param block
     * @return
     */
    public Protection findProtection(Block block) {
        // getBlock() of a protection in an unloaded world answers null, and the
        // callers pass it straight through
        if (block == null) {
            return null;
        }

        return findProtection(block.getState());
    }

    /**
     * Find a protection linked to the block
     *
     * @param state
     * @return
     */
    public Protection findProtection(BlockState state) {
        // If the block type is AIR, then we have a problem .. but attempt to load a protection anyway
        // Note: this call stems from a very old bug in Bukkit that likely does not exist anymore at all
        //       but is kept just incase. At one point getBlock() in Bukkit would sometimes say a block
        //       is an eir block even though the client and server sees it differently (ie a chest).
        //       This was of course very problematic!
        // Every block interaction runs through here. During "/lwc admin reload
        // database" the handle is briefly null, and the dereferences below threw
        // an NPE out of the click.
        if (state == null || physicalDatabase == null) {
            return null;
        }

        // a block whose world is being unloaded has no world here; there is
        // nothing to look a protection up in
        if (state.getWorld() == null) {
            return null;
        }

        if (state.getType() == Material.AIR) {
            // We won't be able to match any other blocks anyway, so the least we can do is attempt to load a protection
            return physicalDatabase.loadProtection(state.getWorld().getName(), state.getX(), state.getY(), state.getZ());
        }

        // Create a protection finder
        ProtectionFinder finder = new ProtectionFinder(this);

        // Search for a protection
        boolean result = finder.matchBlocks(state);

        Protection found = null;

        // We're done, load the possibly loaded protection
        if (result) {
            found = finder.loadProtection();
        }

        if (found == null) {
            protectionCache.addKnownNull(protectionCache.cacheKey(state.getLocation()));
        }

        return found;
    }

    /**
     * Find a protection linked to the block at [x, y, z]
     *
     * @param world
     * @param x
     * @param y
     * @param z
     * @return
     */
    public Protection findProtection(World world, int x, int y, int z) {
        if (world == null) {
            return null;
        }

        return findProtection(new Location(world, x, y, z));
    }

    /**
     * Check if a player has either access to lwc.admin or the specified node
     *
     * @param sender
     * @param node
     * @return
     */
    public boolean hasAdminPermission(CommandSender sender, String node) {
        return isAdmin(sender) || hasPermission(sender, node, "lwc.admin");
    }

    /**
     * Check if a player is an LWC admin -- Console defaults to *YES*
     *
     * @param sender
     * @return
     */
    public boolean isAdmin(CommandSender sender) {
        Player player = getBukkitPlayer(sender);

        // console (and anything else that is not a player) defaults to *YES*
        return player == null || isAdmin(player);
    }

    /**
     * Check a player for a node, using a fallback as a default (e.g lwc.protect)
     *
     * @param sender
     * @param node
     * @param fallback
     * @return
     */
    public boolean hasPermission(CommandSender sender, String node, String... fallback) {
        // a wrapped player has to be unwrapped first, see getBukkitPlayer():
        // treating it as "not a player" granted every node to it
        Player player = getBukkitPlayer(sender);

        if (player == null) {
            return true;
        }

        // An explicitly denied node must win. Before this, a permission plugin
        // entry of "-lwc.create.donation" was overruled by the lwc.protect
        // fallback (default: true) and players could still create donation
        // chests (issue #703). Only fall back when the node is not set at all.
        if (isPermissionExplicitlySet(player, node)) {
            return hasPermission(player, node);
        }

        boolean hasNode = hasPermission(player, node);

        if (!hasNode) {
            for (String temp : fallback) {
                if (hasPermission(player, temp)) {
                    return true;
                }
            }
        }

        return hasNode;
    }

    /**
     * Check whether a permission node has an explicit value (granted or denied)
     * for the given player rather than the plugin.yml default.
     *
     * @param player
     * @param node
     * @return
     */
    private boolean isPermissionExplicitlySet(Player player, String node) {
        if (node == null) {
            return false;
        }

        try {
            return player.isPermissionSet(node.toLowerCase(Locale.ROOT));
        } catch (NoSuchMethodError e) {
            // very old server without per-node lookups: behave as before
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Check if a player has either access to lwc.protect or the specified node
     *
     * @param sender
     * @param node
     * @return
     */
    public boolean hasPlayerPermission(CommandSender sender, String node) {
        return hasPermission(sender, node, "lwc.protect");
    }

    /**
     * Check if a mode is enabled
     *
     * @param mode
     * @return
     */
    public boolean isModeEnabled(String mode) {
        return configuration.getBoolean("modes." + mode + ".enabled", true);
    }

    /**
     * Check if a mode is whitelisted for a player
     *
     * @param mode
     * @return
     */
    public boolean isModeWhitelisted(Player player, String mode) {
        return hasPermission(player, "lwc.mode." + mode, "lwc.allmodes");
    }

    /**
     * Check a block to see if it is protectable
     *
     * @param block
     * @return
     */
    /**
     * Is this player still not logged in to the server's login plugin?
     * <p/>
     * Used to gate protections on big servers that run AuthMe/LoginSecurity: a
     * player who has not authenticated is not yet the account they claim to be,
     * so none of their LWC rights can be trusted (#714, #805, #660). Servers
     * without such a plugin, or with the check switched off in core.yml, are
     * unaffected.
     *
     * @param player the player
     * @return TRUE if the player may not use protections yet
     */
    public boolean isLoginMissing(Player player) {
        return requireLogin && player != null && !AuthGate.isAuthenticated(player);
    }

    public boolean isProtectable(Block block) {
        // Every caller passes whatever Bukkit or a protection handed it, and a
        // block whose world was unloaded answers a null location: the settings
        // lookup then threw out of the admin rebuild loop, which walks every
        // coordinate of every protection it was asked to rebuild
        if (block == null) {
            return false;
        }

        // No early return for a null Material: a block from a mod has none, and
        // bailing out here made it impossible to protect such a block even
        // after it was added to core.yml by id (#676, #748, #847, #559). The
        // configuration decides, and it can be matched by numeric id.
        if (isWorldExcluded(block.getWorld())) {
            return false;
        }

        return Boolean.parseBoolean(resolveProtectionConfiguration(block, "enabled"));
    }

    /**
     * Read <code>protections.disabledWorlds</code> into {@link #excludedWorlds}.
     */
    private void loadExcludedWorlds() {
        excludedWorlds.clear();

        requireLogin = configuration == null || configuration.getBoolean("optional.requireLogin", true);

        if (configuration == null) {
            return;
        }

        for (String world : configuration.getStringList("protections.disabledWorlds", new ArrayList<String>())) {
            if (world != null && !world.trim().isEmpty()) {
                excludedWorlds.add(world.trim().toLowerCase(Locale.ROOT));
            }
        }
    }

    /**
     * Check whether LWC is switched off for the given world.
     * <p/>
     * Five separate reports asked for a way to keep LWC on for one world and
     * off for another (#407, #472, #815, #931, #949); world permissions were
     * the only workaround and they need a permissions plugin per world.
     *
     * @param world
     * @return true if protections cannot be created or enforced in this world
     */
    public boolean isWorldExcluded(World world) {
        if (world == null) {
            return false;
        }

        return excludedWorlds.contains(world.getName().toLowerCase(Locale.ROOT));
    }

    /**
     * Check a block to see if it is protectable
     *
     * @param state
     * @return
     */
    public boolean isProtectable(BlockState state) {
        // A BlockState answers the world it was taken from, so a protection in a
        // disabled world has to be refused here too: ProtectionFinder derives
        // its protectables through this overload, and without the check a broken
        // double chest in a world LWC is switched off for still reported
        // "protectable" and the half that remained was offered a lock.
        if (state == null) {
            return false;
        }

        if (state.getWorld() != null && isWorldExcluded(state.getWorld())) {
            return false;
        }

        // see isProtectable(Block): modded blocks have no Material
        return Boolean.parseBoolean(resolveProtectionConfiguration(state, "enabled"));
    }

    /**
     * Get the appropriate config value for the block (protections.block.node)
     *
     * @param block
     * @param node
     * @return
     */
    public String resolveProtectionConfiguration(Block block, String node) {
        // A caller can hand in a protection's block while the protection's
        // world is not loaded, and Protection.getBlock() answers null then. The
        // dereference below threw an NPE out of every such call (the destroy,
        // free and modify modules all pass it straight through), so answer with
        // the global default instead.
        if (block == null) {
            return configuration.getString("protections." + node);
        }

        // A block added by a mod has no Material: CraftBlock#getType() is
        // Material.getMaterial(id), which is null above the vanilla range. The
        // dereference below is what produced "An internal error occurred" on
        // modded servers (#762, #535). Fall back to the numeric id, which is
        // all such a block has, so it can still be configured by id in core.yml.
        Material material = block.getType();
        int blockId = material != null ? material.getId() : block.getTypeId();
        String cacheKey = block.getData() + "-" + blockId + "-" + node;

        if (protectionConfigurationCache.has(cacheKey)) {
            // resolve() also answers a memoised "not configured" with null
            return protectionConfigurationCache.resolve(cacheKey, ProtectionConfigurationCache.NONE);
        }

        List<String> names = configurationNames(material, blockId, block.getData());

        String value = configuration.getString("protections." + node);

        for (String name : names) {
            String temp = configuration.getString("protections.blocks." + name + "." + node);

            if (temp != null && !temp.isEmpty()) {
                value = temp;
            }
        }

        cacheProtectionConfiguration(cacheKey, value);
        return value;
    }

    /**
     * Get the appropriate config value for the block (protections.block.node)
     *
     * @param state
     * @param node
     * @return
     */
    public String resolveProtectionConfiguration(BlockState state, String node) {
        // See resolveProtectionConfiguration(Block, String): a caller can hand
        // in the state of a block whose chunk is gone, and the dereference below
        // threw out of the lookup. Answer with the global default.
        if (state == null) {
            return configuration.getString("protections." + node);
        }

        // See resolveProtectionConfiguration(Block, String): a modded block has
        // no Material and only its numeric id is available.
        Material material = state.getType();
        int blockId = material != null ? material.getId() : state.getTypeId();
        String cacheKey = state.getRawData() + "-" + blockId + "-" + node;

        if (protectionConfigurationCache.has(cacheKey)) {
            // resolve() also answers a memoised "not configured" with null
            return protectionConfigurationCache.resolve(cacheKey, ProtectionConfigurationCache.NONE);
        }

        List<String> names = configurationNames(material, blockId, state.getRawData());

        String value = configuration.getString("protections." + node);

        for (String name : names) {
            String temp = configuration.getString("protections.blocks." + name + "." + node);

            if (temp != null && !temp.isEmpty()) {
                value = temp;
            }
        }

        cacheProtectionConfiguration(cacheKey, value);
        return value;
    }

    /**
     * Get the appropriate config value for the block (protections.block.node)
     *
     * @param material
     * @param node
     * @return
     */
    public String resolveProtectionConfiguration(Material material, String node) {
        if (material == null) {
            return configuration.getString("protections." + node);
        }

        String cacheKey = "00-" + material.toString() + "-" + node;
        if (protectionConfigurationCache.has(cacheKey)) {
            // resolve() also answers a memoised "not configured" with null
            return protectionConfigurationCache.resolve(cacheKey, ProtectionConfigurationCache.NONE);
        }

        List<String> names = configurationNames(material, material.getId(), -1);

        String value = configuration.getString("protections." + node);

        for (String name : names) {
            String temp = configuration.getString("protections.blocks." + name + "." + node);

            if (temp != null && !temp.isEmpty()) {
                value = temp;
            }
        }

        cacheProtectionConfiguration(cacheKey, value);
        return value;
    }

    /**
     * Remember a resolved protection setting, including "there is no such key".
     * <p/>
     * {@code protections.enabled} is not in the shipped core.yml at all (only
     * {@code protections.blocks.<name>.enabled} is), so every look at a block
     * that is not protectable - the grass under a player's feet, for instance -
     * resolves to null. See {@link ProtectionConfigurationCache} for why a bare
     * map cannot hold that answer.
     *
     * @param cacheKey the block/data/node key
     * @param value    the resolved value, may be null
     */
    private void cacheProtectionConfiguration(String cacheKey, final String value) {
        protectionConfigurationCache.resolve(cacheKey, new ProtectionConfigurationCache.Lookup() {
            public String lookup() {
                return value;
            }
        });
    }

    /**
     * Load sqlite (done only when LWC is loaded so memory isn't used unnecessarily)
     */
    public void load() {
        configuration = Configuration.load("core.yml");
        registerCoreModules();

        // check for upgrade before everything else
        new ConfigPost300().run();

        // Resolved here, not in onEnable(): the config conversion above can
        // change database.adapter, and the database object does not exist yet,
        // so every reader of DefaultType (PhysDB, the backup thread, /lwc admin
        // cleanup) sees the converted value. Deciding in onEnable() meant the
        // decision was taken before the conversion had a chance to run.
        plugin.loadDatabase();

        Statistics.init();

        physicalDatabase = new PhysDB();
        databaseThread = new DatabaseThread(this);

        // Permissions init
        permissions = new SuperPermsPermissions();

        // LWC is `load: startup` (it must see blocks placed before the world is
        // fully up), so onEnable() runs BEFORE permission plugins exist. A class
        // that keeps a reference to the other plugin captured at construction
        // time therefore kept `null` forever: with PermissionsBukkit installed,
        // LWC never saw a single group, so group limits and group AC entries
        // silently did nothing. Only classes that look the provider up on every
        // call are safe to pick here; Vault re-registers itself on /lwc reload.
        if (resolvePlugin("Vault") != null) {
            permissions = new VaultPermissions();
        } else if (resolvePlugin("PermissionsEx") != null) {
            permissions = new PEXPermissions();
        } else if (resolvePlugin("bPermissions") != null) {
            permissions = new bPermissions();
        }

        // Currency init
        currency = new NoCurrency();

        if (resolvePlugin("Vault") != null) {
            currency = new VaultCurrency();
        } else if (resolvePlugin("iConomy") != null) {
            // Our own iConomy fork (Max-Haswell/iConomy) is the only iConomy LWC
            // talks to: it ships the com.iCo6.* compatibility layer, and the
            // adapter reaches it through reflection, so LWC carries no
            // compile-time dependency on iConomy at all. The upstream iConomy 5
            // and iConomy 6 jars are gone: nobody runs them and they are no
            // longer available.
            currency = new iConomyCurrency();
        } else if (resolvePlugin("BOSEconomy") != null) {
            currency = new BOSECurrency();
        } else if (resolvePlugin("Essentials") != null) {
            currency = new EssentialsCurrency();
        }

        plugin.getUpdater().init();

        // Say exactly where the data lives: for SQLite that is a local file in
        // the plugin folder, for MySQL/MariaDB the server and database name.
        if (Database.DefaultType == Database.Type.SQLite) {
            log(ServerLanguage.message("startup.database.path.sqlite", physicalDatabase.getDatabasePath()));
        } else {
            // the MySQL branch used to print the same "local file" wording for a
            // server and database, so the line named a file that does not exist
            log(ServerLanguage.message("startup.database.path.server", Database.DefaultType,
                    physicalDatabase.getServerPath()));
        }
        try {
            // before the connection exists, so the keepalive thread knows that
            // "not connected" means "still starting", not "lost"
            physicalDatabase.markStarted();

            if (!physicalDatabase.connect()) {
                Bukkit.getPluginManager().disablePlugin(plugin);
                return;
            }

            // which engine is really loaded, not the one the pom asks for: the
            // server can put its own older org.sqlite.JDBC in front of the
            // bundled one, and then ALTER TABLE ... DROP COLUMN is rejected with
            // a syntax error nobody can explain from the log.
            //
            // AFTER connect(), and that is the whole point: the version comes
            // from "SELECT sqlite_version()" on the open connection, so the
            // line printed before connect() could only ever say "engine unknown
            // (driver unknown)", which is exactly the line it printed - and it
            // looked like an old driver while the driver was the bundled one.
            if (Database.DefaultType == Database.Type.SQLite) {
                try {
                    log(physicalDatabase.describeSQLiteEngine());
                } catch (Throwable e) {
                    // diagnostics must never keep the plugin from starting
                }
            }

            physicalDatabase.load();
        } catch (ModuleException e) {
            // The schema could not be brought up to date, so the tables the
            // rest of load() needs are not there. Carrying on used to end in
            // "no such table: lwc_internal/protections" from precache() and a
            // plugin that looked loaded for a second and then disabled itself.
            // The database already logged the step that failed; stop here, with
            // the cause instead of a stray stack trace.
            throw e;
        } catch (Exception e) {
            e.printStackTrace();
        }

        // check any major conversions
        new MySQLPost200().run();

        // precache protections
        physicalDatabase.precache();

        // We are now done loading!
        moduleLoader.loadAll();
    }

    /**
     * Register the core modules for LWC
     */
    private void registerCoreModules() {
        // MCPC
        registerModule(new LWCMCPCSupport(this));

        // core
        registerModule(new LimitsV2());
        registerModule(new LimitsModule());
        registerModule(new CreateModule());
        registerModule(new ModifyModule());
        registerModule(new DestroyModule());
        registerModule(new FreeModule());
        registerModule(new InfoModule());
        registerModule(new UnlockModule());
        registerModule(new OwnersModule());
        registerModule(new DoorsModule());
        registerModule(new DebugModule());
        registerModule(new CreditsModule());
        registerModule(new FixModule());
        registerModule(new HistoryModule());
        registerModule(new ConfirmModule());

        // admin commands
        registerModule(new BaseAdminModule());
        registerModule(new AdminCache());
        registerModule(new AdminCleanup());
        registerModule(new AdminClear());
        registerModule(new AdminFind());
        registerModule(new AdminFlush());
        registerModule(new AdminForceOwner());
        registerModule(new AdminLocale());
        registerModule(new AdminPurge());
        registerModule(new AdminReload());
        registerModule(new AdminRemove());
        registerModule(new AdminDebug());
        registerModule(new com.griefcraft.modules.entities.EntityModule());
        registerModule(new AdminReport());
        registerModule(new AdminVersion());
        registerModule(new AdminQuery());
        registerModule(new AdminPurgeBanned());
        registerModule(new AdminExpire());
        registerModule(new AdminDump());
        registerModule(new AdminRebuild());
        registerModule(new AdminBackup());
        registerModule(new AdminView());

        // /lwc setup
        registerModule(new BaseSetupModule());
        registerModule(new DatabaseSetupModule());
        registerModule(new LimitsSetup());

        // flags
        registerModule(new BaseFlagModule());
        registerModule(new RedstoneModule());
        registerModule(new MagnetModule());

        // modes
        registerModule(new BaseModeModule());
        registerModule(new PersistModule());
        registerModule(new DropTransferModule());
        registerModule(new NoSpamModule());

        // non-core modules but are included with LWC anyway
        if (resolvePlugin("WorldGuard") != null) {
            registerModule(new WorldGuard());
        }

        if (resolvePlugin("Towny") != null) {
            registerModule(new Towny());
        }
    }

    /**
     * Register a module
     *
     * @param module
     */
    private void registerModule(Module module) {
        moduleLoader.registerModule(plugin, module);
    }

    /**
     * Get a plugin by the name. Does not have to be enabled, and will remain disabled if it is disabled.
     *
     * @param name
     * @return
     */
    private Plugin resolvePlugin(String name) {
        Plugin temp = plugin.getServer().getPluginManager().getPlugin(name);

        if (temp == null) {
            return null;
        }

        return temp;
    }

    /**
     * Copy as many stacks as fit into the target array.
     * <p/>
     * Split out of {@link #mergeInventories(List)} so the bounds handling can be
     * tested without a server. The old loop wrote straight into the array with
     * an unchecked index, and on the 55th item the catch block around it called
     * mergeInventories() again with the same arguments - the same exception,
     * forever, i.e. a StackOverflowError instead of a result.
     *
     * @param target   the array to fill
     * @param contents the stacks to copy, may be null
     * @param index    the first free slot
     * @return the next free slot (== target.length when the array is full)
     */
    static int copyStacks(ItemStack[] target, ItemStack[] contents, int index) {
        if (target == null || contents == null) {
            return index;
        }

        for (ItemStack stack : contents) {
            if (index >= target.length) {
                return index;
            }

            target[index] = stack;
            index++;
        }

        return index;
    }

    /**
     * Merge inventories into one
     *
     * @param blocks
     * @return
     */
    public ItemStack[] mergeInventories(List<Block> blocks) {
        ItemStack[] stacks = new ItemStack[54];
        int index = 0;

        if (blocks == null) {
            return stacks;
        }

        for (Block block : blocks) {
            if (block == null || !(block.getState() instanceof InventoryHolder)) {
                continue;
            }

            InventoryHolder holder = (InventoryHolder) block.getState();
            Inventory inventory = holder.getInventory();

            // Add all of the items from this inventory.
            //
            // The index has to be checked against the array: this used to throw
            // ArrayIndexOutOfBoundsException on the 55th item, and the catch
            // block below then called the method again with the same arguments -
            // the same exception, forever, until the stack overflowed. A double
            // chest holds 54 slots, so one full double chest plus a hopper is
            // enough to reach it.
            index = copyStacks(stacks, inventory.getContents(), index);

            if (index >= stacks.length) {
                return stacks;
            }
        }

        return stacks;
    }

    /**
     * Process rights inputted for a protection and add or remove them to the given protection
     *
     * @param sender
     * @param protection
     * @param arguments
     */
    public void processRightsModifications(CommandSender sender, Protection protection, String... arguments) {
        // "/cmodify" with no rights after it arrives as an empty argument array,
        // and arguments[0] then threw ArrayIndexOutOfBoundsException out of the
        // interaction handler (the create module passes the rights it read off
        // the command, which can be empty as well)
        if (arguments == null || arguments.length == 0) {
            return;
        }

        // Does it match a protection type?
        try {
            Protection.Type protectionType = Protection.Type.matchType(arguments[0]);

            if (protectionType != null) {
                // If it's being passworded, we need to set the password. Do it
                // before save() so the queued update already carries the hash,
                // and refuse an empty one: "/cmodify password" used to encrypt
                // an empty string and leave a protection nobody could unlock.
                String password = StringUtil.join(arguments, 1);

                if (protectionType == Protection.Type.PASSWORD && password.trim().length() == 0) {
                    sendSimpleUsage(sender, "/cmodify password <Password>");
                    return;
                }

                protection.setType(protectionType);

                if (protectionType == Protection.Type.PASSWORD) {
                    protection.setPassword(encrypt(password));
                }

                protection.save();

                MessageParser typeParser = plugin.getMessageParser();
                String typeName = (typeParser == null ? null : typeParser.parseMessage(protectionType.toString().toLowerCase(Locale.ROOT)));

                if (typeName == null) {
                    // no locale files: show the raw type instead of throwing out
                    // of /cmodify, i.e. out of the command that changed it
                    typeName = StringUtil.capitalizeFirstLetter(protectionType.toString().toLowerCase(Locale.ROOT));
                }

                sendLocale(sender, "protection.typechanged", "type", typeName);
                return;
            }
        } catch (IllegalArgumentException e) {
            // It's normal for this to be thrown if nothing was matched
        }

        for (String value : arguments) {
            boolean remove = false;
            boolean isAdmin = false;
            Permission.Type type = Permission.Type.PLAYER;

            // Gracefully ignore id
            if (value.startsWith("id:")) {
                continue;
            }

            if (value.startsWith("-")) {
                remove = true;
                value = value.substring(1);
            }

            if (value.startsWith("@")) {
                isAdmin = true;
                value = value.substring(1);
            }

            if (value.toLowerCase(Locale.ROOT).startsWith("p:")) {
                type = Permission.Type.PLAYER;
                value = value.substring(2);
            }

            if (value.toLowerCase(Locale.ROOT).startsWith("g:")) {
                type = Permission.Type.GROUP;
                value = value.substring(2);
            }

            if (value.toLowerCase(Locale.ROOT).startsWith("t:")) {
                type = Permission.Type.TOWN;
                value = value.substring(2);
            }

            if (value.toLowerCase(Locale.ROOT).startsWith("town:")) {
                type = Permission.Type.TOWN;
                value = value.substring(5);
            }

            if (value.toLowerCase(Locale.ROOT).startsWith("item:")) {
                type = Permission.Type.ITEM;
                value = value.substring(5);
            }

            if (value.toLowerCase(Locale.ROOT).startsWith("r:")) {
                type = Permission.Type.REGION;
                value = value.substring(2);
            }

            if (value.toLowerCase(Locale.ROOT).startsWith("region:")) {
                type = Permission.Type.REGION;
                value = value.substring(7);
            }

            if (value.trim().isEmpty()) {
                continue;
            }

            String localeChild = type.toString().toLowerCase(Locale.ROOT);

            // If it's a player, convert it to UUID
            if (type == Permission.Type.PLAYER) {
                UUID uuid = UUIDRegistry.getUUID(value);

                if (uuid != null) {
                    value = uuid.toString();
                }
            }

            if (!remove) {
                Permission permission = new Permission(value, type);
                permission.setAccess(isAdmin ? Permission.Access.ADMIN : Permission.Access.PLAYER);

                // add it to the protection and queue it to be saved
                protection.addPermission(permission);
                protection.save();

                if (type == Permission.Type.PLAYER) {
                    sendLocale(sender, "protection.interact.rights.register." + localeChild, "name", UUIDRegistry.formatPlayerName(value), "isadmin", isAdmin ? "[" + Colors.Red + "ADMIN" + Colors.Gold + "]" : "");
                } else {
                    sendLocale(sender, "protection.interact.rights.register." + localeChild, "name", value, "isadmin", isAdmin ? "[" + Colors.Red + "ADMIN" + Colors.Gold + "]" : "");
                }
            } else {
                protection.removePermissions(value, type);
                protection.save();

                if (type == Permission.Type.PLAYER) {
                    sendLocale(sender, "protection.interact.rights.remove." + localeChild, "name", UUIDRegistry.formatPlayerName(value), "isadmin", isAdmin ? "[" + Colors.Red + "ADMIN" + Colors.Gold + "]" : "");
                } else {
                    sendLocale(sender, "protection.interact.rights.remove." + localeChild, "name", value, "isadmin", isAdmin ? "[" + Colors.Red + "ADMIN" + Colors.Gold + "]" : "");
                }
            }
        }
    }

    /**
     * Reload internal data structures
     */
    public void reload() {
        plugin.loadLocales();
        protectionConfigurationCache.clear();
        AuthGate.reset();
        Configuration.reload();
        configuration = Configuration.load("core.yml");
        loadExcludedWorlds();

        // optional.blacklistedBlocks is parsed into a set that the block
        // listener holds, and that set was built once, in its constructor:
        // /lwc admin reload re-read core.yml everywhere else, but an entry added
        // to or removed from the list only took effect after a server restart
        if (plugin.getBlockListener() != null) {
            plugin.getBlockListener().loadAndProcessConfig();
        }

        moduleLoader.dispatchEvent(new LWCReloadEvent());
    }

    /**
     * Reload the database
     */
    public void reloadDatabase() {
        try {
            // load() creates the thread, and destruct() nulls it: a database
            // reload after a failed startup (or after a disable) dereferenced
            // null here and the reload died before it did anything
            if (databaseThread != null) {
                databaseThread.flush();
                databaseThread.stop();
            }

            // The old connection was never closed: every /lwc admin setup dbreload
            // (and the SQLite conversion, which calls this) left a live MySQL
            // connection behind, one per call, until the MySQL server refused new
            // ones or the server was restarted.
            PhysDB previous = physicalDatabase;

            if (previous != null) {
                previous.dispose();
            }

            physicalDatabase = new PhysDB();
            // same order as load(): the flag first, so the keepalive thread of
            // the new DatabaseThread cannot mistake "still connecting" for
            // "connection lost" and reconnect on top of this one
            physicalDatabase.markStarted();

            if (!physicalDatabase.connect()) {
                // connect() answers "did not work" and leaves the connection
                // null; load() then ran its schema steps against nothing,
                // every one of them "failed", and the reload was reported as a
                // failed migration instead of the connection error it was.
                plugin.getLogger().severe(ServerLanguage.message("startup.database.not-connected"));
                return;
            }

            physicalDatabase.load();
            databaseThread = new DatabaseThread(this);
        } catch (ModuleException e) {
            // the schema could not be brought up to date: say which step, the
            // message already names the reason logged by the database
            plugin.getLogger().severe(ServerLanguage.message("startup.database.reload-failed", e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Remove all modes if the player is not in persistent mode
     *
     * @param sender
     */
    public void removeModes(CommandSender sender) {
        if (sender instanceof Player) {
            Player bPlayer = (Player) sender;

            // by object, not by name: looking the name up again can miss the
            // very player this was called for (left, renamed, ambiguous case)
            if (notInPersistentMode(bPlayer)) {
                LWCPlayer wrapped = wrapPlayer(bPlayer);

                if (wrapped != null) {
                    wrapped.removeAllActions();
                }
            }
        } else if (sender instanceof LWCPlayer) {
            removeModes(((LWCPlayer) sender).getBukkitPlayer());
        }
    }

    /**
     * Return if the player is in persistent mode
     *
     * @param player the player to check
     * @return true if the player is NOT in persistent mode
     */
    public boolean notInPersistentMode(String player) {
        return notInPersistentMode(Bukkit.getServer().getPlayer(player));
    }

    /**
     * @param player the online player, may be null
     * @return true if the player is NOT in persistent mode
     */
    public boolean notInPersistentMode(Player player) {
        LWCPlayer wrapped = player != null ? wrapPlayer(player) : null;

        // a player that cannot be wrapped (or has already left) is not in any
        // mode; both nulls used to dereference straight into a NullPointerException
        return wrapped == null || !wrapped.hasMode("persist");
    }

    /**
     * Send the full help to a player
     *
     * @param sender the player to send to
     */
    public void sendFullHelp(CommandSender sender) {
        sendLocale(sender, "help.basic");

        if (isAdmin(sender)) {
            sender.sendMessage("");
            sender.sendMessage(Colors.Red + "/lwc admin - Administration");
        }
    }

    /**
     * Send the simple usage of a command
     *
     * @param player
     * @param command
     */
    public void sendSimpleUsage(CommandSender player, String command) {
        sendLocale(player, "help.simpleusage", "command", command);
    }

    /**
     * @return the configuration object
     */
    public Configuration getConfiguration() {
        return configuration;
    }

    /**
     * @return the Currency handler
     */
    public ICurrency getCurrency() {
        return currency;
    }

    /**
     * @return the backup manager
     */
    public BackupManager getBackupManager() {
        return backupManager;
    }

    /**
     * @return the module loader
     */
    public ModuleLoader getModuleLoader() {
        return moduleLoader;
    }

    /**
     * @return the Permissions handler
     */
    public IPermissions getPermissions() {
        return permissions;
    }

    /**
     * @return physical database object
     */
    public PhysDB getPhysicalDatabase() {
        return physicalDatabase;
    }

    /**
     * @return the plugin class
     */
    public LWCPlugin getPlugin() {
        return plugin;
    }

    /**
     * @return the protection cache
     */
    public ProtectionCache getProtectionCache() {
        return protectionCache;
    }

    /**
     * @return the update thread
     */
    public DatabaseThread getDatabaseThread() {
        return databaseThread;
    }

    /**
     * @return the plugin version
     */
    public double getVersion() {
        // "4.5.59" parses, "4.5.59-beta1" does not: the version comes from the
        // plugin description, i.e. from the pom at build time, so a suffix turns
        // this into a NumberFormatException for every API caller. Read the
        // leading number and answer 0 when there is none.
        String version = plugin.getDescription().getVersion();

        if (version == null) {
            return 0;
        }

        try {
            return Double.parseDouble(version.trim());
        } catch (NumberFormatException e) {
            // fall through to the prefix scan
        }

        // the longest numeric prefix that parses (e.g "4.5.59" out of
        // "4.5.59-beta1")
        for (int end = version.length(); end > 0; end--) {
            try {
                return Double.parseDouble(version.substring(0, end).trim());
            } catch (NumberFormatException e) {
                // keep shortening
            }
        }

        return 0;
    }

    /**
     * Server API version derived from {@link Bukkit#getBukkitVersion()}.
     * <p/>
     * 1.7.x reports "1.7.10-R0.1-SNAPSHOT" and returns 7, 1.8.x returns 8.
     * Used to keep 1.8-only workarounds away from 1.7 servers (e.g. HaswellCore,
     * the 1.7.10 Crucible/Thermos fork).
     *
     * @return the minor API version, 0 when it cannot be determined
     */
    public static int getApiVersion() {
        String version = Bukkit.getBukkitVersion();

        if (version == null || version.isEmpty()) {
            return 0;
        }

        // "1.7.10-R0.1-SNAPSHOT" and "1.8.8-R0.1-SNAPSHOT" both expose the
        // minor version in the second component, which is all we need here
        String[] parts = version.split("\\.");

        if (parts.length < 2) {
            return 0;
        }

        try {
            return Integer.parseInt(parts[1].replaceAll("\\D.*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * @return true if history logging is enabled
     */
    public boolean isHistoryEnabled() {
        return !configuration.getBoolean("core.disableHistory", false);
    }

}
