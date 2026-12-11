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

package com.griefcraft.modules.pluginsupport;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Permission;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCAccessEvent;
import com.griefcraft.scripting.event.LWCProtectionRegisterEvent;
import com.palmergames.bukkit.towny.object.Coord;
import com.palmergames.bukkit.towny.object.Town;
import com.palmergames.bukkit.towny.object.TownBlock;
import com.palmergames.bukkit.towny.object.TownyUniverse;
import com.palmergames.bukkit.towny.object.TownyWorld;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

public class Towny extends JavaModule {

    /**
     * If Towny borders are to be used
     */
    private boolean townyBorders;

    /**
     * The Towny plugin
     */
    private com.palmergames.bukkit.towny.Towny towny;

    /**
     * Load the module
     */
    @Override
    public void load(LWC lwc) {
        this.townyBorders = lwc.getConfiguration().getBoolean("core.townyBorders", false);

        // check for Towny
        Plugin townyPlugin = lwc.getPlugin().getServer().getPluginManager().getPlugin("Towny");

        // abort !
        if (townyPlugin == null) {
            return;
        }

        // getPlugin() answers the plugin manager's entry, which is only a Towny
        // instance when the class loaders agree. A build that ships its own
        // com.palmergames classes (or a proxy plugin with the same name) used to
        // turn that cast into a ClassCastException out of LWC's module loading,
        // which aborts the whole module list - every other module then silently
        // stopped loading as well.
        if (townyPlugin instanceof com.palmergames.bukkit.towny.Towny) {
            this.towny = (com.palmergames.bukkit.towny.Towny) townyPlugin;
        } else {
            lwc.log("Towny is installed but is not the expected Towny class: Towny support stays off.");
        }
    }

    /**
     * Cancel the event and inform the player that they cannot protect there
     *
     * @param event
     */
    private void trigger(LWCProtectionRegisterEvent event) {
        event.getLWC().sendLocale(event.getPlayer(), "lwc.towny.blocked");
        event.setCancelled(true);
    }

    @Override
    public void onAccessRequest(LWCAccessEvent event) {
        Player player = event.getPlayer();
        Protection protection = event.getProtection();

        if (event.getAccess() != Permission.Access.NONE) {
            return;
        }

        if (protection.getType() != Protection.Type.PRIVATE) {
            return;
        }

        if (towny == null) {
            return;
        }

        // A protection can name several towns (/cmodify t:TownA t:TownB), and
        // the permissions are a HashSet - the loop walks them in no fixed order.
        // Writing the answer straight into the event made the result depend on
        // that order: one town the player is a resident of granted PLAYER, and
        // the next town they are NOT in then set it back to NONE. The same
        // protection then opened or refused depending on how the set happened to
        // be ordered, i.e. differently after a restart.
        //
        // The rule is the one WorldGuard already uses: a permission can only
        // raise the access, never take away what another one granted.
        Permission.Access access = event.getAccess();
        String playerName = player.getName();

        for (Permission permission : protection.getPermissions()) {
            if (permission.getType() != Permission.Type.TOWN) {
                continue;
            }

            String townName = permission.getName();

            if (playerName == null || townName == null) {
                // a player with no name yet (1.7.10, right after joining) is a
                // resident of nothing, and hasResident(null) throws
                continue;
            }

            // Does the town exist?
            try {
                Town town = towny.getTownyUniverse().getTown(townName);

                if (town == null) {
                    // the town in the permission does not exist (renamed or
                    // disbanded). This returned out of the loop, so every later
                    // TOWN permission was never looked at - including the one
                    // that would have granted the player access.
                    continue;
                }

                // check if the player is a resident of said town
                if (town.hasResident(playerName)) {
                    // They're in the town :-)
                    access = raise(access, Permission.Access.PLAYER, permission);
                }

                // If they're the major, let them admin the protection.
                // getMayor() answers null for a town without a mayor (a
                // disbanded or half-created town), and the dereference threw an
                // NPE - inside the try, so the whole permission was skipped and
                // the comment below never applied
                // (kept as plain null checks on each getter so no extra Towny
                // type has to be imported into the core module)
                if (town.getMayor() != null && town.getMayor().getName() != null
                        && town.getMayor().getName().equalsIgnoreCase(playerName)) {
                    access = raise(access, Permission.Access.ADMIN, permission);
                }
            } catch (Exception e) {
                // Towny answers a checked exception for an unknown town; this
                // one permission simply does not apply, the next one may
                continue;
            }
        }

        event.setAccess(access);
    }

    /**
     * Raise an access level to a candidate, never lower it.
     * <p/>
     * Split out so the rule can be checked without Towny: the level granted by
     * one TOWN permission must not be revoked by another one that does not
     * apply, because the loop order is the order of a HashSet.
     *
     * @param current    the level collected so far
     * @param candidate  the level this permission would grant
     * @param permission the permission the candidate came from
     * @return the higher of the two levels, never null
     */
    static Permission.Access raise(Permission.Access current, Permission.Access candidate, Permission permission) {
        if (current == null) {
            current = Permission.Access.NONE;
        }

        if (candidate == null) {
            return current;
        }

        // the entry itself caps what it can grant: a TOWN permission stored with
        // NONE grants nothing, whatever the player's standing in that town is.
        // An entry without a level (a row written before rights were stored, or
        // hand-edited) is read as a plain grant, the same way
        // Permission.decodeJSON() reads a missing one.
        Permission.Access ceiling = permission == null || permission.getAccess() == null
                ? Permission.Access.PLAYER : permission.getAccess();

        if (candidate.ordinal() > ceiling.ordinal()) {
            candidate = ceiling;
        }

        return candidate.ordinal() > current.ordinal() ? candidate : current;
    }

    /**
     * Just a note: catching NotRegisteredException (which where an Exception is caught is where its thrown)
     * will throw a ClassNotFoundException when Towny is not installed.
     */
    @Override
    public void onRegisterProtection(LWCProtectionRegisterEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!townyBorders || towny == null) {
            return;
        }

        // the block being protected
        Block block = event.getBlock();

        // Get the towny world
        TownyWorld world = null;

        try {
            try {
                world = towny.getTownyUniverse().getWorld(block.getWorld().getName());
            } catch (IncompatibleClassChangeError e) {
                // Towny Advanced
                try {
                    // We need to use Reflection because of the two TownyUniverse instances
                    // loaded (to retain Towny: CE support)
                    Method method = TownyUniverse.class.getDeclaredMethod("getWorld", String.class);

                    // resolve the world
                    // the method is static!
                    world = (TownyWorld) method.invoke(null, block.getWorld().getName());
                } catch (Exception ex) {
                    // no world or something bad happened
                    trigger(event);
                    return;
                }
            }
        } catch (Exception e) {
            // No world, don't let them protect it!
            trigger(event);
            return;
        }

        // the reflection branch above assigns whatever the method returned,
        // which can be null without an exception being thrown
        if (world == null) {
            trigger(event);
            return;
        }

        if (!world.isUsingTowny()) {
            return;
        }

        // attempt to get the town block
        TownBlock townBlock = null;

        try {
            townBlock = world.getTownBlock(Coord.parseCoord(block));
        } catch (Exception e) {
            // No world, don't let them protect it!
            trigger(event);
        }
    }

}
