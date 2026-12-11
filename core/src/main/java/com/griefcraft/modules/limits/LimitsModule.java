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

package com.griefcraft.modules.limits;

import com.griefcraft.lwc.LWC;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCReloadEvent;
import com.griefcraft.scripting.event.LWCProtectionRegisterEvent;
import com.griefcraft.util.config.Configuration;
import org.apache.commons.lang.StringUtils;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;
import java.util.Locale;


public class LimitsModule extends JavaModule {

    /**
     * The permission node for type: default protections
     */
    public static final String PERMISSION_NODE_GLOBAL = "lwc.limit.";

    /**
     * NODE.BLOCK.limit
     */
    public static final String PERMISSION_NODE_BLOCK = "lwc.limit.block.";

    /**
     * Limits type
     */
    public enum Type {
        /**
         * Undefined type
         */
        NULL,

        /**
         * Combines all blocks together into one
         * This type ignores chest:, furnace:, etc
         */
        DEFAULT,

        /**
         * Limits are defined per-block
         */
        CUSTOM;

        public static Type resolve(String name) {
            for (Type type : values()) {
                if (type.toString().equalsIgnoreCase(name)) {
                    return type;
                }
            }

            return NULL;
        }
    }

    private Configuration configuration = Configuration.load("limits.yml", false);

    /**
     * Cached protection counts, keyed by "owner:blockId" (blockId -1 = all).
     * <p/>
     * Keying and invalidation live in {@link ProtectionCountCache}: the owner
     * the registration hooks see is a UUID, while the limit check has the player
     * name, so both have to be reduced to the same key or nothing is ever
     * invalidated.
     */
    private final ProtectionCountCache protCountCache = new ProtectionCountCache();

    /**
     * Integer value that represents unlimited protections
     */
    private int UNLIMITED = Integer.MAX_VALUE;

    /**
     * If protection limits are enabled
     */
    private boolean enabled = true;

    public LimitsModule() {
        enabled = LWC.getInstance().getConfiguration().getBoolean("optional.useProtectionLimits", true);
    }

    /**
     * Is there a limits.yml behind this module?
     * <p/>
     * The 3.x conversion in {@code PhysDB.doUpdate301()} reads this: with no
     * file there is nowhere to write the converted values, and converting anyway
     * would drop the table and lose them.
     *
     * @return TRUE when the limits configuration could be loaded
     */
    public boolean hasConfiguration() {
        return configuration != null;
    }

    /**
     * Set a config value in the configuration
     *
     * @param path
     * @param value
     */
    public void set(String path, Object value) {
        // limits.yml is loaded without extraction (see the field), so it answers
        // null on a server where the file is missing. The 3.x limits conversion
        // and the /lwc setup commands write through here, and the dereference
        // threw out of whichever step was running (the conversion then logged
        // "converting the limits table failed" and left the rows behind, which
        // reads like the limits themselves were broken).
        if (configuration == null) {
            return;
        }

        configuration.setProperty(path, value);
    }

    /**
     * Save the configuration
     */
    public boolean save() {
        if (configuration == null) {
            return false;
        }

        return configuration.save();
    }

    /**
     * Check if a player has reached their protection limit for a specific block type
     *
     * @param player
     * @param block
     * @return true if the player reached their limit
     */
    public boolean hasReachedLimit(Player player, Block block) {
        if (configuration == null) {
            return false;
        }

        // a null player or block is not something this module can count for:
        // LimitsV2.sendLimits() passes a null material for the "default" line,
        // and the dereference below threw out of /climits and out of
        // /lwc setup limits. Answering "not reached" is what a caller that has
        // nothing to check expects.
        if (player == null || block == null) {
            return false;
        }

        String typeName = resolveString(player, "type");

        // A player entry that only sets a number (e.g. "limit: 5") leaves "type"
        // empty. In that case the limits type has to fall back to master's, not
        // to NULL -- that is what made limits look like they were ignored.
        if (typeName == null || typeName.trim().isEmpty()) {
            typeName = "default";
        }

        int limit = mapProtectionLimit(player, block.getTypeId(), typeName);

        // if they're limit is unlimited, how could they get above it? :)
        if (limit == UNLIMITED) {
            return false;
        }

        Type type = Type.resolve(typeName);

        // An unknown or missing "type:" value used to fall through to the
        // UnsupportedOperationException below, which aborted the whole event
        // dispatch and let the protection through unchecked.
        if (type == Type.NULL) {
            type = Type.DEFAULT;
        }

        int protections; // 0 = *

        // The cache is keyed by the player's UUID, which is exactly what the
        // protection owner holds. Keying by the name (what this used to do)
        // meant the registration and removal hooks - which see the owner, a
        // UUID - could never find the entry, so a count read once was never
        // invalidated.
        String ownerKey = player.getUniqueId() != null ? player.getUniqueId().toString() : player.getName();

        switch (type) {
            case CUSTOM:
                protections = countProtections(ownerKey, block.getTypeId());
                break;

            case DEFAULT:
                protections = countProtections(ownerKey, -1);
                break;

            default:
                throw new UnsupportedOperationException("Limit type " + type.toString() + " is undefined in LimitsModule::hasReachedLimit");
        }

        return protections >= limit;
    }

    /**
     * Protection counts, cached per player (and optionally per block id).
     * <p/>
     * Counting with <code>SELECT COUNT(*)</code> on every placed block was one
     * of the load sources behind #618, #734 and #795 - with limits enabled
     * every block placement ran a table scan on a table with tens of
     * thousands of rows. The cache lives until something changes the number,
     * and {@link #invalidateCounts()} is called from the registration hooks.
     *
     * @param player  the player name or UUID; only used for the database query
     * @param blockId the block id, or -1 for all protections
     * @return how many protections the player has
     */
    private int countProtections(String player, int blockId) {
        Integer cached = protCountCache.get(player, blockId);

        if (cached != null) {
            return cached;
        }

        LWC lwc = LWC.getInstance();

        // This runs from the registration event, i.e. from the block the player
        // just placed, and the database is gone after "/lwc admin reload
        // database" that could not reconnect (or a startup whose connect
        // failed). The dereference threw a NullPointerException out of the
        // placement itself. Nothing is cached in that case: the real count is
        // read again as soon as the database is back.
        if (lwc.getPhysicalDatabase() == null) {
            return 0;
        }

        int count = blockId < 0
                ? lwc.getPhysicalDatabase().getProtectionCount(player)
                : lwc.getPhysicalDatabase().getProtectionCount(player, blockId);

        protCountCache.put(player, blockId, count);
        return count;
    }

    /**
     * Forget the cached protection counts. Called whenever a protection is
     * created, removed or changes owner.
     */
    public void invalidateCounts() {
        protCountCache.clear();
    }

    /**
     * Adjust the cached counts for a single player after one of their
     * protections appeared or disappeared. Adjusting is much cheaper than
     * clearing: with limits enabled a player who builds a lot would otherwise
     * flush the whole cache on every single block placed.
     * <p/>
     * When the entry is not there yet there is nothing to adjust, and that is
     * fine - the next limit check reads the count from the database, which
     * already contains this protection.
     *
     * @param owner   the protection owner, a name or a UUID
     * @param blockId the block id of the protection that changed
     * @param delta   +1 when a protection was added, -1 when it was removed
     */
    private void adjustCounts(String owner, int blockId, int delta) {
        protCountCache.adjust(owner, blockId, delta);
    }

    /**
     * Search the player's permissions for a permission and return it
     * Depending on this is used, this can become O(scary)
     *
     * @param player
     * @param prefix
     * @return
     */
    public PermissionAttachmentInfo searchPermissions(Player player, String prefix) {
        for (PermissionAttachmentInfo attachment : player.getEffectivePermissions()) {
            String permission = attachment.getPermission();

            // check for the perm node
            if (attachment.getValue() && permission.startsWith(prefix)) {
                // Bingo!
                return attachment;
            }
        }

        return null;
    }

    /**
     * Search permissions for an integer and if found, return it
     *
     * @param player
     * @param prefix
     * @return
     */
    public int searchPermissionsForInteger(Player player, String prefix) {
        // Several nodes can start with the same prefix (lwc.limit.block.54.5 next
        // to lwc.limit.*), and getEffectivePermissions() has no defined order.
        // Taking the first match meant that any non-numeric node made
        // Integer.parseInt throw, the whole limits module aborted, and players
        // could lock as many blocks as they wanted. Scan all of them and use the
        // highest readable value instead.
        int best = -1;

        for (PermissionAttachmentInfo attachment : player.getEffectivePermissions()) {
            String permission = attachment.getPermission();

            if (!attachment.getValue() || permission == null || !permission.startsWith(prefix)) {
                continue;
            }

            String suffix = permission.substring(prefix.length());

            // lwc.limit.* and lwc.limit.block.* are wildcards, not a value
            if (suffix.indexOf('.') >= 0 || suffix.indexOf('*') >= 0) {
                continue;
            }

            int value;

            try {
                value = Integer.parseInt(suffix.trim());
            } catch (NumberFormatException e) {
                // not a limit node, e.g. lwc.limit.unlimited (a separate perm)
                continue;
            }

            if (value > best) {
                best = value;
            }
        }

        return best;
    }

    /**
     * Get the protection limits for a player
     *
     * @param player
     * @param blockId
     * @return
     */
    public int mapProtectionLimit(Player player, int blockId) {
        return mapProtectionLimit(player, blockId, resolveString(player, "type"));
    }

    /**
     * Same as {@link #mapProtectionLimit(Player, int)} but with the limits type
     * already resolved, so that callers which normalise an empty type and the
     * permission scan below cannot disagree about it.
     *
     * @param player
     * @param blockId
     * @param typeName
     * @return
     */
    public int mapProtectionLimit(Player player, int blockId, String typeName) {
        if (configuration == null) {
            return 0;
        }

        int limit = -1;
        Type type = Type.resolve(typeName == null || typeName.trim().isEmpty() ? "default" : typeName);

        // Try permissions
        int globalLimit = searchPermissionsForInteger(player, PERMISSION_NODE_GLOBAL);

        // Was it found?
        if (globalLimit >= 0) {
            return globalLimit;
        }

        // Try the block id now
        int blockLimit = searchPermissionsForInteger(player, PERMISSION_NODE_BLOCK + blockId + ".");

        // -1 means "no node with that prefix". 0 is a perfectly good limit
        // ("no more of these"), but the old "!= -1" check was right by accident;
        // spell it out so a 0 is never mistaken for "not found".
        if (blockLimit >= 0) {
            return blockLimit;
        }

        switch (type) {

            case DEFAULT:
                limit = resolveInteger(player, "limit");
                break;

            case CUSTOM:
                // first try the block id
                limit = resolveInteger(player, blockId + "");

                // and now try the name
                Material material = blockId > 0 ? Material.getMaterial(blockId) : null;

                if (limit == -1 && material != null) {
                    String name = StringUtils.replace(material.toString().toLowerCase(Locale.ROOT), "block", "");

                    if (name.endsWith("_")) {
                        name = name.substring(0, name.length() - 1);
                    }

                    limit = resolveInteger(player, name);
                }

                // if it's STILL null, fall back
                if (limit == -1) {
                    limit = resolveInteger(player, "limit");
                }
                break;

        }

        return limit == -1 ? UNLIMITED : limit;
    }

    /**
     * Resolve a configuration node for a player. Tries nodes in this order:
     * <pre>
     * players.PLAYERNAME.node
     * groups.GROUPNAME.node
     * master.node
     * </pre>
     *
     * @param player
     * @param node
     * @return
     */
    private String resolveString(Player player, String node) {
        LWC lwc = LWC.getInstance();

        // resolve the limits type
        String value;

        // try the player
        value = configuration.getString("players." + player.getName() + "." + node);

        // try the player's groups
        if (value == null) {
            for (String groupName : lwc.getPermissions().getGroups(player)) {
                if (groupName == null || groupName.isEmpty() || value != null) {
                    continue;
                }

                // only the group's own node here. map() would fall back to
                // master.<node> from inside this loop, so the first group
                // without the node already answered with master's value - and
                // the order getGroups() returns is up to the permission plugin,
                // so a group that does set it could be passed over. That made
                // the effective limit depend on which group came back first.
                value = configuration.getString("groups." + groupName + "." + node);
            }
        }

        // if all else fails, use master
        if (value == null) {
            value = map("master." + node);
        }

        return value != null && !value.isEmpty() ? value : null;
    }

    /**
     * Resolve an integer for a player
     *
     * @param player
     * @param node
     * @return
     */
    private int resolveInteger(Player player, String node) {
        LWC lwc = LWC.getInstance();

        // resolve the limits type
        int value = -1;

        // try the player
        String temp = configuration.getString("players." + player.getName() + "." + node);

        if (temp != null && !temp.isEmpty()) {
            value = parseInt(temp);
        }

        // try the player's groups
        if (value == -1) {
            for (String groupName : lwc.getPermissions().getGroups(player)) {
                if (groupName != null && !groupName.isEmpty()) {
                    // the group's own node only: map() fell back to master from
                    // inside this loop, so a group without the node counted as
                    // "master's value" and the best-of-groups comparison below
                    // was really best-of (some groups + master, in whichever
                    // order the permission plugin listed them)
                    temp = configuration.getString("groups." + groupName + "." + node);

                    if (temp != null && !temp.isEmpty()) {
                        int resolved = parseInt(temp);

                        // Is it higher than what we already have?
                        if (resolved > value) {
                            value = resolved;
                        }
                    }
                }
            }
        }

        // if all else fails, use master
        if (value == -1) {
            temp = map("master." + node);

            if (temp != null && !temp.isEmpty()) {
                value = parseInt(temp);
            }
        }

        // Default to 0, not -1 if it is still -1
        return value;
    }

    /**
     * Parse an int
     *
     * @param input
     * @return
     */
    private int parseInt(String input) {
        if (input.equalsIgnoreCase("unlimited")) {
            return UNLIMITED;
        }

        try {
            return Integer.parseInt(input.trim());
        } catch (NumberFormatException e) {
            // one bad value in limits.yml used to throw out of the protection
            // registration handler, where ModuleLoader rethrows it as a
            // ModuleException and the player sees an internal error
            LWC.getInstance().log("Ignoring limits.yml value \"" + input + "\": expected a number or \"unlimited\"");
            return -1;
        }
    }

    @Override
    public void onReload(LWCReloadEvent event) {
        // read again on reload: it was read once, when the module was built
        enabled = LWC.getInstance().getConfiguration().getBoolean("optional.useProtectionLimits", true);
        protCountCache.clear();
    }

    /**
     * Get the value from either the path or the master value if it's null
     * <p/>
     * Only for a lookup that is not already one of a series of alternatives:
     * calling this from inside the group loop makes master answer for the first
     * group that does not set the node, which turns "the group that sets it"
     * into "whichever group the permission plugin listed first".
     *
     * @param path
     * @return
     */
    private String map(String path) {
        String value = configuration.getString(path);

        if (value == null) {
            int lastIndex = path.lastIndexOf(".");
            String node = path.substring(lastIndex + 1);

            value = configuration.getString("master." + node);
        }

        if (value == null) {
            value = "";
        }

        return value;
    }

    @Override
    public void onPostRegistration(com.griefcraft.scripting.event.LWCProtectionRegistrationPostEvent event) {
        if (!enabled || event.getProtection() == null) {
            return;
        }

        adjustCounts(event.getProtection().getOwner(), event.getProtection().getBlockId(), 1);
    }

    @Override
    public void onPostRemoval(com.griefcraft.scripting.event.LWCProtectionRemovePostEvent event) {
        if (!enabled || event.getProtection() == null) {
            return;
        }

        adjustCounts(event.getProtection().getOwner(), event.getProtection().getBlockId(), -1);
    }

    @Override
    public void onRegisterProtection(LWCProtectionRegisterEvent event) {
        if (!enabled || event.isCancelled()) {
            return;
        }

        LWC lwc = event.getLWC();
        Player player = event.getPlayer();
        Block block = event.getBlock();

        if (hasReachedLimit(player, block)) {
            lwc.sendLocale(player, "protection.exceeded");
            event.setCancelled(true);
        }
    }

}
