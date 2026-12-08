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

package com.griefcraft.modules.entities;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.util.Colors;
import com.griefcraft.util.ProtectableEntities;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.List;

/**
 * <code>/centity</code> - protect the entity the player is looking at
 * (item frame, painting, storage minecart) and <code>/cunlockentity</code> to
 * remove it again.
 * <p/>
 * Why a separate command pair instead of extending /cprivate: a block command
 * takes the block the player clicked, and Bukkit hands the clicked entity in a
 * different event. Reusing /cprivate would mean it sometimes protects a block
 * behind the frame, which is worse than an explicit command.
 * <p/>
 * The protection itself is an ordinary LWC protection row with its "entity"
 * column set, so rights, flags, history, /cinfo and /cmodify all work
 * unchanged. See docs/entity-protections.md.
 */
public class EntityModule extends JavaModule {

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();

        String[] args = event.getArgs();

        if (args.length == 0) {
            return;
        }

        boolean protect = args[0].equalsIgnoreCase("entity") || args[0].equalsIgnoreCase("centity");
        boolean remove = args[0].equalsIgnoreCase("unlockentity") || args[0].equalsIgnoreCase("cunlockentity");

        if (!protect && !remove) {
            return;
        }

        event.setCancelled(true);

        if (!(sender instanceof Player)) {
            lwc.sendLocale(sender, "protection.admin.noconsole");
            return;
        }

        Player player = (Player) sender;

        if (lwc.isLoginMissing(player)) {
            lwc.sendLocale(player, "protection.notauthenticated");
            return;
        }

        Entity target = findTarget(player);

        if (target == null || !ProtectableEntities.isProtectable(target)) {
            player.sendMessage(Colors.Red + "Look at an item frame, a painting or a storage minecart.");
            return;
        }

        String entityUuid = target.getUniqueId().toString();
        Protection existing = lwc.findEntityProtection(target);

        if (remove) {
            if (existing == null) {
                player.sendMessage(Colors.Red + "That " + ProtectableEntities.describe(target) + " is not protected.");
                return;
            }

            if (!existing.isOwner(player) && !lwc.isAdmin(player)) {
                lwc.sendLocale(player, "protection.accessdenied");
                return;
            }

            existing.remove();
            player.sendMessage(Colors.Green + "Protection removed from that " + ProtectableEntities.describe(target) + ".");
            return;
        }

        if (existing != null) {
            lwc.sendLocale(player, "protection.interact.error.alreadyregistered", "block", ProtectableEntities.describe(target));
            return;
        }

        if (!ProtectableEntities.isEnabled(lwc, target)) {
            player.sendMessage(Colors.Red + "Protecting a " + ProtectableEntities.describe(target)
                    + " is switched off in core.yml (protections.entityBlocks).");
            return;
        }

        if (!lwc.hasPermission(player, "lwc.create.private", "lwc.create", "lwc.protect")) {
            lwc.sendLocale(player, "protection.accessdenied");
            return;
        }

        String type = args.length > 1 ? args[1].toLowerCase() : "private";
        Protection.Type protectionType;

        if (type.equals("public")) {
            protectionType = Protection.Type.PUBLIC;
        } else if (type.equals("donation")) {
            protectionType = Protection.Type.DONATION;
        } else {
            protectionType = Protection.Type.PRIVATE;
        }

        // The registration event is what enforces the protection limits
        // (LimitsModule and LimitsV2 cancel it), what checks WorldGuard regions
        // and what runs every other module's hook. Entity protections were
        // registered straight into the database, so /centity ignored all of it
        // while /cprivate enforced it. There is no block for an entity, so the
        // event carries the block the entity is standing on - that is what the
        // limit check counts block ids from.
        com.griefcraft.scripting.event.LWCProtectionRegisterEvent registerEvent =
                new com.griefcraft.scripting.event.LWCProtectionRegisterEvent(player, target.getLocation().getBlock());

        lwc.getModuleLoader().dispatchEvent(registerEvent);

        if (registerEvent.isCancelled()) {
            return;
        }

        // no database (a failed startup, or "/lwc admin reload database" that could
        // not reconnect): every /centity went through this dereference and threw
        if (lwc.getPhysicalDatabase() == null) {
            player.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
            return;
        }

        Protection protection = lwc.getPhysicalDatabase().registerEntityProtection(
                entityUuid, protectionType, target.getWorld().getName(), player.getUniqueId().toString(),
                target.getLocation().getBlockX(), target.getLocation().getBlockY(), target.getLocation().getBlockZ());

        if (protection == null) {
            player.sendMessage(Colors.Red + "Could not save the protection, see the server log.");
            return;
        }

        lwc.getProtectionCache().addProtection(protection);
        lwc.getModuleLoader().dispatchEvent(new com.griefcraft.scripting.event.LWCProtectionRegistrationPostEvent(protection));

        // give the new row a transaction in the history, exactly like a block
        // protection gets from registerProtection
        try {
            com.griefcraft.model.History history = protection.createHistoryObject();
            history.setPlayer(protection.getOwner());
            history.setType(com.griefcraft.model.History.Type.TRANSACTION);
            history.setStatus(com.griefcraft.model.History.Status.ACTIVE);
            history.addMetaData("creator=" + player.getName());
            history.saveNow();
        } catch (Throwable ignored) {
            // history is optional; a failure here must not lose the protection
        }

        lwc.sendLocale(player, "protection.interact.create.finalize");
        player.sendMessage(Colors.Gray + "Protected: " + ProtectableEntities.describe(target)
                + " (" + protection.typeToString() + ")");
    }

    /**
     * The entity the player is looking at, within reach.
     *
     * @param player the player
     * @return the entity, or null if there is none
     */
    private Entity findTarget(Player player) {
        List<Entity> nearby = player.getNearbyEntities(5, 5, 5);
        Entity best = null;
        double bestDot = 0.9D;

        for (Entity entity : nearby) {
            if (!ProtectableEntities.isProtectable(entity)) {
                continue;
            }

            // Is it in front of the player? Compare the direction to it with
            // where the player is looking; this avoids intercepting clicks and
            // therefore cannot fight with the click handling of a mod.
            org.bukkit.util.Vector toEntity = entity.getLocation().toVector().subtract(player.getEyeLocation().toVector());

            if (toEntity.lengthSquared() < 0.01) {
                continue;
            }

            double dot = toEntity.normalize().dot(player.getEyeLocation().getDirection().normalize());

            if (dot > bestDot) {
                bestDot = dot;
                best = entity;
            }
        }

        return best;
    }

}
