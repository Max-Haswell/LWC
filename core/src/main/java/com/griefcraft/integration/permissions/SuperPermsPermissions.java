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

package com.griefcraft.integration.permissions;

import com.griefcraft.integration.IPermissions;
import com.griefcraft.lwc.LWC;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.Locale;

public class SuperPermsPermissions implements IPermissions {

    /**
     * The group prefix to use to lookup in Permissions - can be overrided in core.yml with groupPrefix: 'new.prefix.'
     * Must include leading period (.)
     * <p/>
     * Default: lwc.group.
     */
    private String groupPrefix;

    /**
     * The prefix is read on every call, not once here.
     * <p/>
     * PermissionsBukkit and several other SuperPerms bridges hand their groups
     * to players as {@code <prefix><group>} nodes, so this prefix is what makes
     * a group AC entry such as {@code /cmodify g:Builder} do anything at all.
     * It used to be captured when the class was constructed, and the object is
     * built once during startup: a changed {@code core.groupPrefix} was ignored
     * until the server was restarted, and an admin who "fixed" it with
     * {@code /lwc admin reload} saw no effect and had no way to tell why.
     */
    public SuperPermsPermissions() {
        groupPrefix = defaultGroupPrefix();
    }

    /**
     * @return the group prefix from core.yml, or the generic SuperPerms one
     */
    private static String defaultGroupPrefix() {
        LWC lwc = LWC.getInstance();

        if (lwc == null || lwc.getConfiguration() == null) {
            return "group.";
        }

        return lwc.getConfiguration().getString("core.groupPrefix", "group.");
    }

    // modified implementation by ZerothAngel ( https://github.com/Hidendra/LWC/issues/88#issuecomment-2017807 )
    public List<String> getGroups(Player player) {
        // re-read so /lwc admin reload can change it
        groupPrefix = defaultGroupPrefix();

        List<String> groups = new ArrayList<String>();

        if (player == null) {
            // LimitsV2 asks for the groups of the player it is about to limit,
            // and a player object can be gone by the time an async task runs
            return groups;
        }

        // duplicate names are dropped: the same group can be attached by more
        // than one plugin (a group and a "*" node, or two permission plugins
        // during a migration), and everything that consumes this list treats it
        // as a set of groups
        Set<String> seen = new LinkedHashSet<String>();

        for (PermissionAttachmentInfo pai : player.getEffectivePermissions()) {
            String permission = pai.getPermission();

            if (permission == null || !permission.startsWith(groupPrefix)) {
                continue;
            }

            String name = permission.substring(groupPrefix.length());

            // a group is a single node, so "group.admin" is a group but
            // "group.admin.rank.5" is a node *inside* one. The old code added
            // the whole tail as a group name, which never matches a group AC
            // entry or a groups.<name> limit and only wasted lookups
            if (name.length() == 0 || name.indexOf('.') >= 0 || name.indexOf('*') >= 0) {
                continue;
            }

            // The effective list contains the nodes the player has *denied* as
            // well, as value=false. Adding those turned a group the player was
            // removed from (a negated node such as {@code group.Builder: false})
            // into a live membership, i.e. a removed player kept their access
            // through a group at the chest they no longer belonged to.
            boolean value;

            try {
                value = player.hasPermission(permission);
            } catch (Throwable e) {
                // a broken permission plugin must not lock anyone out
                value = pai.getValue();
            }

            if (!value) {
                continue;
            }

            // group AC entries and the groups.<name> limits are matched
            // case-insensitively (Protection.getAccess uses equalsIgnoreCase,
            // LimitsV2 lowercases the key), so "group.Builder" and
            // "group.builder" are one group here as well
            if (seen.add(name.toLowerCase(Locale.ROOT))) {
                groups.add(name);
            }
        }

        return groups;
    }

}
