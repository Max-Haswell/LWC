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

import com.griefcraft.lwc.LWC;
import com.griefcraft.lwc.LWCPlugin;
import com.griefcraft.model.Flag;
import com.griefcraft.model.Protection;
import org.bukkit.block.Block;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityBreakDoorEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityInteractEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.painting.PaintingBreakByEntityEvent;
import org.bukkit.event.painting.PaintingBreakEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.plugin.Plugin;

public class LWCEntityListener implements Listener {

    /**
     * The plugin instance
     */
    private LWCPlugin plugin;

    public LWCEntityListener(LWCPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Item frames and paintings: someone is trying to break one.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHangingBreak(HangingBreakEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Protection protection = lwc.findEntityProtection(event.getEntity());

        if (protection == null) {
            return;
        }

        Entity remover = event instanceof HangingBreakByEntityEvent
                ? ((HangingBreakByEntityEvent) event).getRemover()
                : null;

        if (!mayBreak(lwc, protection, event.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION, remover)) {
            event.setCancelled(true);
        }
    }

    /**
     * Older 1.7.10 servers (and CraftBukkit builds before the cause/remover pair
     * was split into HangingBreakEvent/HangingBreakByEntityEvent) announce a
     * frame or painting break **only** as this event. Without a handler here, a
     * protected frame was completely unprotected on such a server.
     * <p/>
     * This event is also fired for a protected painting together with the newer
     * one: cancelling is idempotent, so handling both changes nothing there.
     *
     * @deprecated the API deprecates it in favour of HangingBreakEvent, but the
     *             servers LWC targets still fire it, so it is handled on purpose
     */
    @Deprecated
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPaintingBreak(PaintingBreakEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Protection protection = lwc.findEntityProtection(event.getPainting());

        if (protection == null) {
            return;
        }

        Entity remover = event instanceof PaintingBreakByEntityEvent
                ? ((PaintingBreakByEntityEvent) event).getRemover()
                : null;

        // this API only knows an entity cause: no remover means nobody who can
        // have access, so the painting stays protected
        if (!mayBreak(lwc, protection, false, remover)) {
            event.setCancelled(true);
        }
    }

    /**
     * Shared rule for "may this protection be destroyed": the remover has to be
     * a logged in player with access, and explosions never destroy a protection.
     *
     * @param lwc        the plugin
     * @param protection the entity protection
     * @param explosion  was this an explosion
     * @param remover    the entity that caused it, may be null (physics, water)
     * @return TRUE if the protection may be destroyed
     */
    private boolean mayBreak(LWC lwc, Protection protection, boolean explosion, Entity remover) {
        if (explosion) {
            // the same rule blocks follow: an explosion never removes a protection
            return false;
        }

        Player player = remover instanceof Player ? (Player) remover : null;

        return player != null && !lwc.isLoginMissing(player) && lwc.canAccessProtection(player, protection);
    }

    /**
     * Item frames and paintings: right-clicking one takes the item out or
     * rotates it (#392).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Player player = event.getPlayer();
        Protection protection = lwc.findEntityProtection(event.getRightClicked());

        if (protection == null) {
            return;
        }

        if (lwc.isLoginMissing(player) || !lwc.canAccessProtection(player, protection)) {
            event.setCancelled(true);
            lwc.enforceAccess(player, protection, null, false);
            lwc.sendLocale(player, "protection.general.locked.private", "block",
                    com.griefcraft.util.ProtectableEntities.describe(event.getRightClicked()), "owner", protection.getOwner());
        }
    }

    /**
     * Storage carts: damaging or destroying one destroys its contents (#691,
     * #882).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleDamage(VehicleDamageEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        Entity vehicle = event.getVehicle();

        if (!com.griefcraft.util.ProtectableEntities.isProtectable(vehicle)) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Protection protection = lwc.findEntityProtection(vehicle);

        if (protection == null) {
            return;
        }

        Entity attacker = event.getAttacker();
        Player player = attacker instanceof Player ? (Player) attacker : null;

        if (player == null || lwc.isLoginMissing(player) || !lwc.canAccessProtection(player, protection)) {
            event.setCancelled(true);
        }
    }

    /**
     * Storage carts: a protected cart cannot be destroyed by anything else
     * either (fire, creeper, a piston, /kill).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleDestroy(VehicleDestroyEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        Entity vehicle = event.getVehicle();

        if (!com.griefcraft.util.ProtectableEntities.isProtectable(vehicle)) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Protection protection = lwc.findEntityProtection(vehicle);

        if (protection == null) {
            return;
        }

        Entity attacker = event.getAttacker();
        Player player = attacker instanceof Player ? (Player) attacker : null;

        if (player == null || lwc.isLoginMissing(player) || !lwc.canAccessProtection(player, protection)) {
            event.setCancelled(true);
        }
    }

    /**
     * A protected storage cart stays where its owner left it: entering and
     * leaving is fine, but it must not be taken away by someone else.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleEnter(VehicleEnterEvent event) {
        if (!LWC.ENABLED) {
            return;
        }

        Entity vehicle = event.getVehicle();

        if (!com.griefcraft.util.ProtectableEntities.isProtectable(vehicle)) {
            return;
        }

        LWC lwc = plugin.getLWC();
        Protection protection = lwc.findEntityProtection(vehicle);

        if (protection == null || !(event.getEntered() instanceof Player)) {
            return;
        }

        Player player = (Player) event.getEntered();

        if (lwc.isLoginMissing(player) || !lwc.canAccessProtection(player, protection)) {
            event.setCancelled(true);
            lwc.sendLocale(player, "protection.general.locked.private", "block",
                    com.griefcraft.util.ProtectableEntities.describe(vehicle), "owner", protection.getOwner());
        }
    }

    @EventHandler
    public void entityInteract(EntityInteractEvent event) {
        // the only two handlers in this class without the guard: after the
        // plugin was disabled (or while it is reloading) the instance is gone
        // and the lookup below threw out of a fire-and-forget event
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        Block block = event.getBlock();

        // getBlock() answers null for an interaction that is not with a block
        // (or for a build that fires the event with nothing under the entity):
        // the dereference below threw out of the event instead of simply
        // leaving the interaction alone
        if (block == null) {
            return;
        }

        Protection protection = plugin.getLWC().findProtection(block.getLocation());

        if (protection != null) {
            boolean allowEntityInteract = Boolean.parseBoolean(plugin.getLWC().resolveProtectionConfiguration(block, "allowEntityInteract"));

            if (!allowEntityInteract) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void entityBreakDoor(EntityBreakDoorEvent event) {
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        Block block = event.getBlock();

        // See if there is a protection there
        Protection protection = plugin.getLWC().findProtection(block.getLocation());

        if (protection != null) {
            // protections.allowEntityBreakDoor
            boolean allowEntityBreakDoor = Boolean.parseBoolean(plugin.getLWC().resolveProtectionConfiguration(block, "allowEntityBreakDoor"));

            if (!allowEntityBreakDoor) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        LWC lwc = LWC.getInstance();

        for (Block block : event.blockList()) {
            Protection protection = plugin.getLWC().findProtection(block.getLocation());

            if (protection != null) {
                boolean ignoreExplosions = Boolean.parseBoolean(lwc.resolveProtectionConfiguration(protection.getBlock(), "ignoreExplosions"));

                if (!(ignoreExplosions || protection.hasFlag(Flag.Type.ALLOWEXPLOSIONS))) {
                    event.setCancelled(true);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityExplodeMonitor(EntityExplodeEvent event) {
        if (!LWC.ENABLED || event.isCancelled()) {
            return;
        }

        LWC lwc = LWC.getInstance();

        for (Block block : event.blockList()) {
            Protection protection = plugin.getLWC().findProtection(block.getLocation());

            if (protection != null) {
                boolean ignoreExplosions = Boolean.parseBoolean(lwc.resolveProtectionConfiguration(protection.getBlock(), "ignoreExplosions"));

                if (ignoreExplosions || protection.hasFlag(Flag.Type.ALLOWEXPLOSIONS)) {
                    // If creeper heal is active for the block, halt all thrusters!
                    if (isCreeperHealActive(event.getEntity())) {
                        break;
                    }

                    protection.remove();
                }
            }
        }
    }

    /**
     * Check if the CreeperHeal plugin is active. If it is, we shouldn't remove protections
     *
     * @return
     */
    private boolean isCreeperHealActive(Entity entity) {
        if (entity == null) {
            return false;
        }

        Plugin creeperHealPlugin = plugin.getServer().getPluginManager().getPlugin("CreeperHeal");

        if (creeperHealPlugin == null) {
            return false;
        }

        // Called through reflection on purpose. Linking against CreeperHeal at
        // class level meant that a server *without* it threw NoClassDefFoundError
        // the moment this class was loaded, and a server with a different
        // CreeperHeal build threw NoSuchMethodError from inside the explosion
        // handler (upstream #672). Reflection fails softly instead.
        String field = entity instanceof Creeper ? "creepers" : (entity instanceof TNTPrimed ? "tnt" : null);

        if (field == null) {
            return false;
        }

        try {
            Class<?> configClass = Class.forName("com.nitnelave.CreeperHeal.config.CreeperConfig");
            Object worldConfig = configClass
                    .getMethod("loadWorld", org.bukkit.World.class)
                    .invoke(null, entity.getWorld());

            if (worldConfig == null) {
                return false;
            }

            java.lang.reflect.Field flag = worldConfig.getClass().getField(field);
            return flag.getBoolean(worldConfig);
        } catch (Throwable e) {
            // no CreeperHeal, an incompatible version, or a renamed field
            return false;
        }
    }

}
