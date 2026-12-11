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

package com.griefcraft.modules.modes;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Action;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.model.Mode;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCBlockInteractEvent;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.scripting.event.LWCDropItemEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import com.herocraftonline.heroes.Heroes;
import com.herocraftonline.heroes.characters.Hero;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.Locale;

public class DropTransferModule extends JavaModule {

    private LWC lwc;

    /**
     * The optional plugins whose check has already been reported as broken
     */
    private final Set<String> warnedIntegrations = new HashSet<String>();

    @Override
    public void load(LWC lwc) {
        this.lwc = lwc;
    }

    /**
     * Report a failed optional-plugin check once per plugin.
     * <p/>
     * These run on every item a player drops, so a broken integration has to be
     * reported once and not once per item.
     *
     * @param integration the name of the plugin
     * @param e           what went wrong
     */
    private void logIntegrationFailure(String integration, Exception e) {
        if (!warnedIntegrations.add(integration)) {
            return;
        }

        LWC.getInstance().log("The " + integration + " check in drop transfer is not working ("
                + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage())
                + "). Items are transferred without it.");
    }

    /**
     * Check if the player is currently drop transferring
     *
     * @param player
     * @return
     */
    private boolean isPlayerDropTransferring(LWCPlayer player) {
        return player.hasMode("+dropTransfer");
    }

    /**
     * Get the drop transfer target for a player
     *
     * @param player
     * @return
     */
    private int getPlayerDropTransferTarget(LWCPlayer player) {
        Mode mode = player.getMode("dropTransfer");

        if (mode == null) {
            return -1;
        }

        String target = mode.getData();

        try {
            return Integer.parseInt(target);
        } catch (NumberFormatException e) {
        }

        return -1;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onDropItem(LWCDropItemEvent event) {
        Player bPlayer = event.getPlayer();
        Item item = event.getEvent().getItemDrop();
        ItemStack itemStack = item.getItemStack();

        // Heroes
        try {
            Plugin heroesPlugin = lwc.getPlugin().getServer().getPluginManager().getPlugin("Heroes");

            if (heroesPlugin != null) {
                Heroes heroes = (Heroes) heroesPlugin;
                Hero hero = heroes.getCharacterManager().getHero(bPlayer);

                if (hero != null && hero.isInCombat()) {
                    return;
                }
            }
        } catch (Exception e) {
            // Heroes is optional and its API moves between releases, so a
            // failure here must not stop the drop - but it must not be silent
            // either: swallowed, it meant items could be transferred out of
            // combat and nothing anywhere said the check was not running.
            logIntegrationFailure("Heroes", e);
        }

        // MobArena
        try {
            Plugin mobarenaPlugin = lwc.getPlugin().getServer().getPluginManager().getPlugin("MobArena");

            if (mobarenaPlugin != null) {
                com.garbagemule.MobArena.MobArena mobarena = (com.garbagemule.MobArena.MobArena) mobarenaPlugin;

                if (mobarena.getArenaMaster().getArenaAtLocation(bPlayer.getLocation()) != null) {
                    return;
                }
            }
        } catch (Exception e) {
            // see the Heroes block above
            logIntegrationFailure("MobArena", e);
        }

        LWCPlayer player = lwc.wrapPlayer(bPlayer);
        int protectionId = getPlayerDropTransferTarget(player);

        if (protectionId == -1) {
            return;
        }

        if (!isPlayerDropTransferring(player)) {
            return;
        }

        // The mode stays armed across "/lwc admin reload database" and a failed
        // startup, and every item the player drops while it is on went through
        // this dereference: without a database the whole drop event threw.
        if (lwc.getPhysicalDatabase() == null) {
            lwc.sendLocale(player, "lwc.nolongerexists");
            player.disableMode(player.getMode("dropTransfer"));
            return;
        }

        Protection protection = lwc.getPhysicalDatabase().loadProtection(protectionId);

        if (protection == null) {
            lwc.sendLocale(player, "lwc.nolongerexists");
            player.disableMode(player.getMode("dropTransfer"));
            return;
        }

        // load the world and the inventory
        World world = player.getServer().getWorld(protection.getWorld());

        if (world == null) {
            lwc.sendLocale(player, "lwc.invalidworld");
            player.disableMode(player.getMode("dropTransfer"));
            return;
        }

        // Don't allow them to transfer items across worlds
        if (bPlayer.getWorld() != world && !lwc.getConfiguration().getBoolean("modes.droptransfer.crossWorld", false)) {
            lwc.sendLocale(player, "lwc.dropxfer.acrossworlds");
            player.disableMode(player.getMode("dropTransfer"));
            return;
        }

        Block block = world.getBlockAt(protection.getX(), protection.getY(), protection.getZ());

        // The target is a protection id that the player picked by clicking a
        // chest, but between the pick and this drop the chest can be broken and
        // the block replaced. depositItems() answers "everything is left over"
        // for a block that is not a container, and the leftovers are handed back
        // below - so the stack is safe, but the player is told "chest full" for
        // what is really "there is no chest there any more". Say it plainly, and
        // turn the mode off: it points at a protection that no longer stores
        // anything.
        if (!(block.getState() instanceof InventoryHolder)) {
            lwc.sendLocale(player, "lwc.dropxfer.notacontainer");
            player.disableMode(player.getMode("dropTransfer"));
            return;
        }

        Map<Integer, ItemStack> remaining = lwc.depositItems(block, itemStack);

        if (remaining.size() > 0) {
            lwc.sendLocale(player, "lwc.dropxfer.chestfull");

            for (ItemStack temp : remaining.values()) {
                // addItem() answers what it could not put in, and that answer
                // was thrown away: with a full inventory the stack went
                // nowhere, and item.remove() a few lines below deleted the
                // dropped item, so the player lost it without a message. Put
                // the leftovers back on the ground instead.
                Map<Integer, ItemStack> rejected = bPlayer.getInventory().addItem(temp);

                for (ItemStack stack : rejected.values()) {
                    bPlayer.getWorld().dropItemNaturally(bPlayer.getLocation(), stack);
                }
            }
        }

        bPlayer.updateInventory(); // if they're in the chest and dropping items, this is required
        item.remove();
    }

    @Override
    public void onProtectionInteract(LWCProtectionInteractEvent event) {
        LWC lwc = event.getLWC();
        Protection protection = event.getProtection();
        Set<String> actions = event.getActions();
        boolean canAccess = event.canAccess();

        Player bPlayer = event.getPlayer();
        LWCPlayer player = lwc.wrapPlayer(bPlayer);

        if (!actions.contains("dropTransferSelect")) {
            return;
        }

        if (!canAccess) {
            lwc.sendLocale(player, "protection.interact.dropxfer.noaccess");
        } else {
            int blockId = protection.getBlockId();
            if (blockId != Material.CHEST.getId() && blockId != Material.TRAPPED_CHEST.getId()) {
                lwc.sendLocale(player, "protection.interact.dropxfer.notchest");
                player.removeAllActions();
                event.setResult(Result.CANCEL);

                return;
            }

            Mode mode = new Mode();
            mode.setName("dropTransfer");
            mode.setData(protection.getId() + "");
            mode.setPlayer(bPlayer);
            player.enableMode(mode);
            mode = new Mode();
            mode.setName("+dropTransfer");
            mode.setPlayer(bPlayer);
            player.enableMode(mode);

            lwc.sendLocale(player, "protection.interact.dropxfer.finalize");
        }

        player.removeAllActions(); // ignore the persist mode
    }

    @Override
    public void onBlockInteract(LWCBlockInteractEvent event) {
        Player player = event.getPlayer();
        Set<String> actions = event.getActions();

        if (!actions.contains("dropTransferSelect")) {
            return;
        }

        // the event carries the live instance; the "lwc" field is only set by
        // load(), so this handler threw a NullPointerException on any server
        // where it ran while the field was still null (a module list that was
        // registered but not loaded yet, e.g. right after a reload)
        LWC lwc = event.getLWC();

        lwc.sendLocale(player, "protection.interact.dropxfer.notprotected");
        lwc.removeModes(player);
    }

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (!event.hasFlag("p", "mode")) {
            return;
        }

        if (event.isCancelled()) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        // /lwc mode with no argument reached args[0] here and threw
        // ArrayIndexOutOfBoundsException out of the event dispatch
        if (args.length == 0) {
            return;
        }

        LWCPlayer player = lwc.wrapPlayer(sender);

        // wrapPlayer() answers null for the console (and a command block):
        // "/lwc mode ..." from the console used to throw an NPE out of the
        // dispatch instead of simply doing nothing
        if (player == null) {
            return;
        }

        String mode = args[0].toLowerCase(Locale.ROOT);

        if (!mode.equals("droptransfer")) {
            return;
        }

        event.setCancelled(true);

        // internal name
        mode = "dropTransfer";

        if (args.length < 2) {
            lwc.sendLocale(player, "protection.modes.dropxfer.help");
            return;
        }

        String action = args[1].toLowerCase(Locale.ROOT);
        String playerName = player.getName();

        if (action.equals("select")) {
            if (isPlayerDropTransferring(player)) {
                lwc.sendLocale(player, "protection.modes.dropxfer.select.error");
                return;
            }

            player.disableMode(player.getMode(mode));

            Action temp = new Action();
            temp.setName("dropTransferSelect");
            temp.setPlayer(player);

            // a pending action from another command (a /lwc -c that was never
            // used) has to be dropped, or the click that selects the chest also
            // registers a protection
            player.removeAllActions();
            player.addAction(temp);
            lwc.sendLocale(player, "protection.modes.dropxfer.select.finalize");
        } else if (action.equals("on")) {
            int target = getPlayerDropTransferTarget(player);

            if (target == -1) {
                lwc.sendLocale(player, "protection.modes.dropxfer.selectchest");
                return;
            }

            Mode temp = new Mode();
            temp.setName("+dropTransfer");
            temp.setPlayer(player.getBukkitPlayer());

            player.enableMode(temp);
            lwc.sendLocale(player, "protection.modes.dropxfer.on.finalize");
        } else if (action.equals("off")) {
            int target = getPlayerDropTransferTarget(player);

            if (target == -1) {
                lwc.sendLocale(player, "protection.modes.dropxfer.selectchest");
                return;
            }

            player.disableMode(player.getMode("+dropTransfer"));
            lwc.sendLocale(player, "protection.modes.dropxfer.off.finalize");
        } else if (action.equals("status")) {
            if (getPlayerDropTransferTarget(player) == -1) {
                lwc.sendLocale(player, "protection.modes.dropxfer.status.off");
            } else {
                if (isPlayerDropTransferring(player)) {
                    lwc.sendLocale(player, "protection.modes.dropxfer.status.active");
                } else {
                    lwc.sendLocale(player, "protection.modes.dropxfer.status.inactive");
                }
            }
        }

    }

}
