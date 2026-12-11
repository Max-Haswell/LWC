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

package com.griefcraft.modules.create;

import com.griefcraft.lwc.LWC;
import com.griefcraft.lwc.MessageParser;
import com.griefcraft.model.Action;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCBlockInteractEvent;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import com.griefcraft.scripting.event.LWCProtectionRegisterEvent;
import com.griefcraft.scripting.event.LWCProtectionRegistrationPostEvent;
import com.griefcraft.sql.PhysDB;
import com.griefcraft.util.StringUtil;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.Locale;

public class CreateModule extends JavaModule {

    @Override
    public void onProtectionInteract(LWCProtectionInteractEvent event) {
        if (event.getResult() != Result.DEFAULT) {
            return;
        }

        if (!event.hasAction("create")) {
            return;
        }

        LWC lwc = event.getLWC();
        Protection protection = event.getProtection();
        Player player = event.getPlayer();

        if (protection.isOwner(player)) {
            lwc.sendLocale(player, "protection.interact.error.alreadyregistered", "block", LWC.materialToString(protection.getBlockId()));
        } else {
            lwc.sendLocale(player, "protection.interact.error.notowner", "block", LWC.materialToString(protection.getBlockId()));
        }

        lwc.removeModes(player);
        event.setResult(Result.CANCEL);
    }

    @Override
    public void onBlockInteract(LWCBlockInteractEvent event) {
        if (event.getResult() != Result.DEFAULT) {
            return;
        }

        if (!event.hasAction("create")) {
            return;
        }

        LWC lwc = event.getLWC();
        Block block = event.getBlock();
        LWCPlayer player = lwc.wrapPlayer(event.getPlayer());

        if (!lwc.isProtectable(block)) {
            return;
        }

        PhysDB physDb = lwc.getPhysicalDatabase();

        // the database is null during a reload and after a failed startup; the
        // registration below cannot run without it, and the NPE it threw was
        // reported as an internal error on the player's click
        if (physDb == null) {
            lwc.sendLocale(player, "protection.interact.create.failed");
            lwc.removeModes(player);
            event.setResult(Result.CANCEL);
            return;
        }

        Action action = player.getAction("create");

        // hasAction() above is answered from a snapshot of the action names, so
        // a module that ran earlier in this very dispatch (or the player
        // disconnecting in between) can already have removed the action: the
        // dereference below then threw a NullPointerException out of the click.
        if (action == null || action.getData() == null) {
            lwc.removeModes(player);
            event.setResult(Result.CANCEL);
            return;
        }

        String actionData = action.getData();

        // the action data is "/lwc -c <type> <rest>" built by LWCPlugin, which
        // splits the player's line on " " itself; splitting it again here is
        // unnecessary, but the pieces it produces are handed to the password
        // and ACL code, so they must not be a regular expression match
        String[] split = StringUtil.splitLiteral(actionData, " ");

        if (split.length == 0 || split[0].isEmpty()) {
            // cannot happen with data written by onCommand(), but the action is
            // a plain object any module may create
            lwc.sendLocale(player, "protection.interact.create.failed");
            lwc.removeModes(player);
            event.setResult(Result.CANCEL);
            return;
        }

        String protectionType = split[0].toLowerCase(Locale.ROOT);
        String protectionData = StringUtil.join(split, 1);

        // The action's data is free text: onCommand() writes what the player
        // typed, but an action is a plain object any module (or a reload of the
        // plugin) can leave behind, and matchType() below throws for anything
        // that is not a protection type. onCommand() catches exactly this
        // exception; here it escaped out of the click handler, i.e. as an
        // internal error on every click with the mode still armed - the player
        // could not even get rid of it by clicking again.
        Protection.Type protectionKind;

        try {
            protectionKind = Protection.Type.matchType(protectionType);
        } catch (IllegalArgumentException e) {
            lwc.removeModes(player);
            event.setResult(Result.CANCEL);
            return;
        }

        // check permissions again (DID THE LITTLE SHIT MOVE WORLDS??!?!?!?!?!?)
        if (!lwc.hasPermission(event.getPlayer(), "lwc.create." + protectionType, "lwc.create", "lwc.protect")) {
            lwc.sendLocale(player, "protection.accessdenied");
            lwc.removeModes(player);
            event.setResult(Result.CANCEL);
            return;
        }

        // A player who has not logged in yet must not be able to register a
        // protection under someone else's name: the account could be anybody
        // (#714, #805, #660).
        if (lwc.isLoginMissing(event.getPlayer())) {
            lwc.sendLocale(event.getPlayer(), "protection.notauthenticated");
            event.setResult(Result.CANCEL);
            return;
        }

        // The owner column holds a UUID for everything written by a current
        // build, but getUniqueId() is null for a wrapper whose Player is gone
        // (and on very old servers): three call sites below called toString() on
        // it and threw a NullPointerException out of the middle of a
        // registration. registerProtection() resolves a name itself, so the
        // name is a valid fallback and the registration still succeeds.
        String ownerKey = player.getUniqueId() != null ? player.getUniqueId().toString() : player.getName();

        if (ownerKey == null) {
            lwc.sendLocale(player, "protection.interact.create.failed");
            lwc.removeModes(player);
            event.setResult(Result.CANCEL);
            return;
        }

        // misc data we'll use later
        String worldName = block.getWorld().getName();
        int blockX = block.getX();
        int blockY = block.getY();
        int blockZ = block.getZ();

        lwc.removeModes(player);
        LWCProtectionRegisterEvent evt = new LWCProtectionRegisterEvent(player.getBukkitPlayer(), block);
        lwc.getModuleLoader().dispatchEvent(evt);

        // another plugin cancelled the registration
        if (evt.isCancelled()) {
            return;
        }

        // The created protection
        Protection protection = null;

        if (protectionType.equals("public")) {
            protection = physDb.registerProtection(block.getTypeId(), Protection.Type.PUBLIC, worldName, ownerKey, "", blockX, blockY, blockZ);
        } else if (protectionType.equals("password")) {
            String password = lwc.encrypt(protectionData);

            protection = physDb.registerProtection(block.getTypeId(), Protection.Type.PASSWORD, worldName, ownerKey, password, blockX, blockY, blockZ);

            // registerProtection() returns null when the row cannot be read
            // back right after the INSERT, so this must not be added blindly
            if (protection != null) {
                player.addAccessibleProtection(protection);
            }
        } else if (protectionType.equals("private") || protectionType.equals("donation")) {
            // the access list is player input, i.e. free text: split() would
            // treat a name such as "a.*" as a pattern and throw (and "a|b" as
            // two names, silently granting the wrong ones)
            String[] rights = StringUtil.splitLiteral(protectionData, " ");

            protection = physDb.registerProtection(block.getTypeId(), protectionKind, worldName, ownerKey, "", blockX, blockY, blockZ);

            if (protection != null) {
                lwc.processRightsModifications(player, protection, rights);
            }
        }

        // A null here means the row could not be written or read back. All
        // three branches used to send "the block has been locked" regardless,
        // so the player walked away believing a chest was locked when the
        // database had nothing.
        if (protection == null) {
            lwc.sendLocale(player, "protection.interact.create.failed");
            event.setResult(Result.CANCEL);
            return;
        }

        lwc.sendLocale(player, "protection.interact.create.finalize");

        if (protectionType.equals("password")) {
            lwc.sendLocale(player, "protection.interact.create.password");
        }

        // tell the modules that a protection was registered
        //
        // Fix the blocks that match it
        protection.removeCache();
        LWC.getInstance().getProtectionCache().addProtection(protection);

        lwc.getModuleLoader().dispatchEvent(new LWCProtectionRegistrationPostEvent(protection));

        event.setResult(Result.CANCEL);
    }

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("c", "create")) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        if (!(sender instanceof Player)) {
            return;
        }

        if (args.length == 0) {
            lwc.sendLocale(sender, "help.creation");
            return;
        }

        LWCPlayer player = lwc.wrapPlayer(sender);

        String full = StringUtil.join(args, 0).trim();
        String type = args[0].toLowerCase(Locale.ROOT);
        String data = StringUtil.join(args, 1);
        event.setCancelled(true);

        /**
         * Allow individual enforcements with e.g lwc.create.private, or just the umbrella lwc.create for all
         */
        if (!lwc.hasPermission(sender, "lwc.create." + type, "lwc.create", "lwc.protect")) {
            lwc.sendLocale(sender, "protection.accessdenied");
            return;
        }

        try {
            switch (Protection.Type.matchType(type)) {
                case PASSWORD:
                    // args.length alone is not enough: "/lwc -c password" arrives
                    // as a single argument and the joined data is then an empty
                    // string, which used to set a password nobody could type
                    if (args.length < 2 || data == null || data.trim().length() == 0) {
                        lwc.sendSimpleUsage(player, "/lwc -c password <Password>");
                        return;
                    }

                    String hiddenPass = StringUtil.transform(data, '*');
                    lwc.sendLocale(player, "protection.create.password", "password", hiddenPass);
                    break;
            }
        } catch (IllegalArgumentException e) {
            // Invalid protection type!
            lwc.sendLocale(player, "help.creation");
            return;
        }

        Action action = new Action();
        action.setName("create");
        action.setPlayer(player);
        action.setData(full);

        player.removeAllActions();
        player.addAction(action);

        // the parser is null when the locale files could not be loaded; the
        // action is already armed at this point, so throwing here left the
        // player in create mode with no message at all
        MessageParser parser = lwc.getPlugin().getMessageParser();
        String typeName = parser == null ? null : parser.parseMessage(type);

        if (typeName == null) {
            typeName = StringUtil.capitalizeFirstLetter(type);
        }

        lwc.sendLocale(player, "protection.create.finalize", "type", typeName);
    }

}
