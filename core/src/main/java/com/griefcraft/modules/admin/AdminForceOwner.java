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

package com.griefcraft.modules.admin;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Action;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCBlockInteractEvent;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import com.griefcraft.util.Colors;
import com.griefcraft.util.UUIDRegistry;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class AdminForceOwner extends JavaModule {

    @Override
    public void onProtectionInteract(LWCProtectionInteractEvent event) {
        if (event.getResult() != Result.DEFAULT) {
            return;
        }

        if (!event.hasAction("forceowner")) {
            return;
        }

        LWC lwc = event.getLWC();
        Protection protection = event.getProtection();
        LWCPlayer player = lwc.wrapPlayer(event.getPlayer());

        Action action = player.getAction("forceowner");

        // the action name list is a snapshot and the action itself can be gone;
        // getData() is also null for an action created without any
        String newOwner = action != null ? action.getData() : null;

        if (protection == null || newOwner == null || newOwner.trim().isEmpty()) {
            lwc.sendLocale(player, "protection.internalerror", "id", "fown");
            lwc.removeModes(player);
            event.setResult(Result.CANCEL);
            return;
        }

        protection.setOwner(newOwner);

        // the click path writes immediately as well: the message below says the
        // protection now belongs to the new player, and a queued save that never
        // reaches the database leaves the old owner in place - the message is then
        // the only thing that was "done"
        protection.saveNow();

        lwc.sendLocale(player, "protection.interact.forceowner.finalize", "player", protection.getFormattedOwnerPlayerName());
        lwc.removeModes(player);
        event.setResult(Result.CANCEL);

    }

    @Override
    public void onBlockInteract(LWCBlockInteractEvent event) {
        if (event.getResult() != Result.DEFAULT) {
            return;
        }

        if (!event.hasAction("forceowner")) {
            return;
        }

        LWC lwc = event.getLWC();
        Player player = event.getPlayer();

        lwc.sendLocale(player, "protection.interact.error.notregistered", "block", LWC.materialToString(event.getBlock()));
        lwc.removeModes(player);
        event.setResult(Result.CANCEL);
    }

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("a", "admin")) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        if (args.length == 0 || !args[0].equals("forceowner")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        if (args.length < 2) {
            lwc.sendSimpleUsage(sender, "/lwc admin forceowner <Player> [ProtectionID]");
            return;
        }

        String newOwner = args[1];

        // did they provide an ID?
        if (args.length > 2) {
            // the id form reads and writes the database; the mode form below
            // only arms the player, so the check has to sit inside this branch
            try {
                int protectionId = Integer.parseInt(args[2]);

                // null during a reload and after a failed startup
                if (lwc.getPhysicalDatabase() == null) {
                    sender.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
                    return;
                }

                Protection protection = lwc.getPhysicalDatabase().loadProtection(protectionId);

                // No protection found
                if (protection == null) {
                    lwc.sendLocale(sender, "lwc.protectionnotfound");
                    return;
                }

                UUID uuid = UUIDRegistry.getUUID(newOwner);

                if (uuid != null) {
                    protection.setOwner(uuid.toString());
                } else {
                    protection.setOwner(newOwner);
                }

                // saveNow(), not save(): save() only queues the protection on the
                // database thread, which flushes on its own schedule - the command
                // answered "done" while the row still had the old owner. If the
                // server stopped (or the database was reloaded) before that flush,
                // the change was lost with no trace: the protection then still
                // belonged to the previous player. Every other admin command that
                // writes a row writes it immediately for the same reason.
                protection.saveNow();

                lwc.sendLocale(sender, "protection.interact.forceowner.finalize", "player", UUIDRegistry.formatPlayerName(newOwner));
                return;
            } catch (NumberFormatException e) {
                lwc.sendLocale(sender, "lwc.invalidprotectionid");
                return;
            }
        }

        if (!(sender instanceof Player)) {
            lwc.sendLocale(sender, "protection.admin.noconsole");
            return;
        }


        LWCPlayer player = lwc.wrapPlayer(sender);
        Action action = new Action();
        action.setName("forceowner");
        action.setPlayer(player);

        UUID uuid = UUIDRegistry.getUUID(newOwner);

        if (uuid != null) {
            action.setData(uuid.toString());
        } else {
            action.setData(newOwner);
        }

        // same rule as the player commands: a pending /lwc -c or /cmodify must
        // not survive into the click that picks the protection to re-own
        player.removeAllActions();
        player.addAction(action);

        lwc.sendLocale(sender, "protection.admin.forceowner.finalize", "player", newOwner);
    }

}