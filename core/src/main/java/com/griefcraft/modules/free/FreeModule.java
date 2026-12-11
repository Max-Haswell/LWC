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

package com.griefcraft.modules.free;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Action;
import com.griefcraft.model.ConfirmAction;
import com.griefcraft.model.History;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCBlockInteractEvent;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.scripting.event.LWCProtectionDestroyEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class FreeModule extends JavaModule {

    @Override
    public void onProtectionInteract(LWCProtectionInteractEvent event) {
        if (event.getResult() != Result.DEFAULT) {
            return;
        }

        if (!event.hasAction("free")) {
            return;
        }

        LWC lwc = event.getLWC();
        Protection protection = event.getProtection();
        Player player = event.getPlayer();
        event.setResult(Result.CANCEL);

        String readonly;

        if (protection == null || protection.isEntityProtection()) {
            readonly = lwc.resolveProtectionConfiguration((Block) null, "readonly-remove");
        } else {
            readonly = lwc.resolveProtectionConfiguration(protection.getBlock(), "readonly-remove");
        }

        // a null protection cannot be removed by anybody: the branches below
        // dereference it (getBlockId(), isOwner(), getRelatedHistory())
        if (protection == null) {
            lwc.removeModes(player);
            return;
        }

        if (!lwc.isAdmin(player) && Boolean.parseBoolean(readonly)) {
            lwc.sendLocale(player, "protection.accessdenied");

            // the "free" action was left armed: every other exit of this handler
            // clears it, and without that the next click anywhere was consumed as
            // another removal attempt on whatever the player happened to hit
            lwc.removeModes(player);
            return;
        }

        if (lwc.hasAdminPermission(player, "lwc.admin.remove") || protection.isOwner(player)) {
            LWCProtectionDestroyEvent evt = new LWCProtectionDestroyEvent(player, protection, LWCProtectionDestroyEvent.Method.COMMAND, true, true);
            lwc.getModuleLoader().dispatchEvent(evt);

            if (!evt.isCancelled()) {
                // bind the player of destroyed the protection
                // We don't need to save the history we modify because it will be saved anyway immediately after this
                for (History history : protection.getRelatedHistory(History.Type.TRANSACTION)) {
                    if (history.getStatus() != History.Status.ACTIVE) {
                        continue;
                    }

                    history.addMetaData("destroyer=" + player.getName());
                    history.addMetaData("destroyerTime=" + System.currentTimeMillis() / 1000L);
                }

                protection.remove();
                lwc.sendLocale(player, "protection.interact.remove.finalize", "block", LWC.materialToString(protection.getBlockId()));
            }

            lwc.removeModes(player);
        } else {
            lwc.sendLocale(player, "protection.interact.error.notowner", "block", LWC.materialToString(protection.getBlockId()));
            lwc.removeModes(player);
        }
    }

    @Override
    public void onBlockInteract(LWCBlockInteractEvent event) {
        if (!event.hasAction("free")) {
            return;
        }

        LWC lwc = event.getLWC();
        Block block = event.getBlock();
        Player player = event.getPlayer();
        event.setResult(Result.CANCEL);

        lwc.sendLocale(player, "protection.interact.error.notregistered", "block", LWC.materialToString(block));
        lwc.removeModes(player);
    }

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("r", "remove")) {
            return;
        }

        final LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        if (!(sender instanceof Player)) {
            return;
        }

        event.setCancelled(true);

        if (!lwc.hasPlayerPermission(sender, "lwc.remove")) {
            lwc.sendLocale(sender, "protection.accessdenied");
            return;
        }

        if (args.length < 1) {
            lwc.sendSimpleUsage(sender, "/lwc -r <protection|modes>");
            return;
        }

        String type = args[0].toLowerCase(Locale.ROOT);
        final LWCPlayer player = lwc.wrapPlayer(sender);

        if (type.equals("protection") || type.equals("chest") || type.equals("furnace") || type.equals("dispenser")) {
            Action action = new Action();
            action.setName("free");
            action.setPlayer(player);

            player.removeAllActions();
            player.addAction(action);

            lwc.sendLocale(sender, "protection.remove.protection.finalize");
        } else if (type.equals("modes")) {
            player.disableAllModes();
            lwc.sendLocale(sender, "protection.remove.modes.finalize");
        } else if (type.equals("allprotections")) {
            // Prompt them for /lwc confirm
            lwc.sendLocale(player, "lwc.remove.allprotections");

            // our callback (remove all of their protections :p)
            Runnable callback = new Runnable() {
                public void run() {
                    // The callback runs when the player types /lwc confirm, which
                    // can be minutes later: by then "/lwc admin reload database"
                    // may have disposed the handle, and the dereference below
                    // threw an NPE instead of telling them nothing was removed.
                    if (lwc.getPhysicalDatabase() == null) {
                        lwc.sendLocale(player, "protection.internalerror", "id", "free");
                        return;
                    }

                    // Get all of the player's protections.
                    //
                    // The list is copied before the loop: loadProtectionsByPlayer()
                    // answers a fresh ArrayList, but every remove() below also
                    // writes history rows and drops the entry from the cache, so
                    // whatever the database returns next must not be walked while
                    // it is being changed under us (an overlapping
                    // /lwc admin purge of the same player does exactly that).
                    List<Protection> protections = new ArrayList<Protection>(
                            lwc.getPhysicalDatabase().loadProtectionsByPlayer(player.getName()));

                    for (Protection protection : protections) {
                        if (protection == null) {
                            continue;
                        }

                        // Remove the protection. remove() is idempotent (it
                        // returns immediately for a protection that is already
                        // gone), which is what makes the copy above safe against
                        // an overlapping /lwc admin purge
                        protection.remove();
                    }

                    // Notify them
                    lwc.sendLocale(player, "lwc.remove.allprotections.success");
                }
            };

            // Create the action
            Action action = new ConfirmAction(callback);
            action.setPlayer(player);

            // Every other action of the player has to go first: "/lwc -c
            // private" followed by "/lwc -r allprotections" used to leave the
            // create action registered, so the next click on a block registered
            // a new protection *and* ran the pending bulk removal. All the other
            // command modules clear the list the same way.
            player.removeAllActions();
            player.addAction(action);
        } else {
            lwc.sendSimpleUsage(sender, "/lwc -r <protection|allprotections|modes>");
        }

    }

}
