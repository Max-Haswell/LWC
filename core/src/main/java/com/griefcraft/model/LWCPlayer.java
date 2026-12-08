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

package com.griefcraft.model;

import com.griefcraft.lwc.LWC;
import com.griefcraft.modules.history.HistoryModule;
import com.griefcraft.util.UUIDRegistry;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class LWCPlayer implements CommandSender {

    /**
     * The LWC instance
     */
    private LWC lwc;

    /**
     * The player instance
     */
    private Player player;

    /**
     * Cache of LWCPlayer objects
     */
    // Events for a joining/leaving player and the actions of a tick can arrive
    // on different threads, and a plain HashMap corrupted by concurrent access
    // answers null (or loops in resize) instead of the cached object: a fresh
    // LWCPlayer means freshly lost actions and modes.
    private final static Map<Player, LWCPlayer> playerCache = new ConcurrentHashMap<Player, LWCPlayer>();

    /**
     * The map of actions the player has
     */
    // The wrapper is cached and shared (playerCache is a ConcurrentHashMap), so
    // two threads can hold the same LWCPlayer: the main thread that handles the
    // click and an async task / another plugin calling the LWC API. A plain
    // HashMap read while another thread is resizing answers null or loops, which
    // here means a silently dropped action (the player's /lock is gone) or a
    // dropped mode.
    private final Map<String, Action> actions = new ConcurrentHashMap<String, Action>();

    /**
     * The modes the player has, keyed by name.
     * <p/>
     * This was a HashSet of Mode objects, and Mode has neither equals() nor
     * hashCode(): every enableMode() with the same name added another entry, and
     * disableMode() then removed only one of them. Concretely,
     * "/cdroptransfer on" after a chest was selected added a second
     * "+dropTransfer", so "/cdroptransfer off" left the player transferring
     * items into the chest; the same happened to the "dropTransfer" mode holding
     * the target id, which then pointed at an older chest.
     */
    private final Map<String, Mode> modes = new ConcurrentHashMap<String, Mode>();

    /**
     * The set of protections the player can access
     */
    // written by the create module and read from interaction handlers that may
    // run off the main thread (an async redstone or plugin-triggered check)
    private final Set<Protection> accessibleProtections =
            Collections.newSetFromMap(new ConcurrentHashMap<Protection, Boolean>());

    public LWCPlayer(LWC lwc, Player player) {
        this.lwc = lwc;
        this.player = player;
    }

    /**
     * Get the LWCPlayer object from a Player object
     *
     * @param player
     * @return
     */
    public static LWCPlayer getPlayer(Player player) {
        // containsKey() + put() is two steps: between them another thread (the
        // event that fires when the player joins, a hopper, a plugin calling
        // LWC's API) could install its own wrapper as well, and whichever put
        // ran last silently threw away the actions the other one held.
        LWCPlayer cached = playerCache.get(player);

        if (cached != null) {
            return cached;
        }

        LWCPlayer created = new LWCPlayer(LWC.getInstance(), player);
        LWCPlayer previous = playerCache.putIfAbsent(player, created);

        return previous != null ? previous : created;
    }

    /**
     * Remove a player from the player cache
     *
     * @param player
     */
    public static void removePlayer(Player player) {
        // this used to call getPlayer() first, which *creates* the wrapper when
        // it is missing - so leaving the server could add an entry, not remove
        // one (and the removal only happened for the copy it had just built if
        // the player was not cached at all)
        playerCache.remove(player);
    }

    /**
     * @return the Bukkit Player object
     */
    public Player getBukkitPlayer() {
        return player;
    }

    /**
     * Get the player's UUID
     *
     * @return player's UUID
     */
    public UUID getUniqueId() {
        if (player == null) {
            // the wrapper is a CommandSender: it can outlive the player it was
            // built for, and callers hand its result straight to a UUID-keyed
            // lookup without checking
            return null;
        }

        return player.getUniqueId();
    }

    /**
     * @return the player's name
     */
    public String getName() {
        return player != null ? player.getName() : null;
    }

    /**
     * Enable a mode on the player
     *
     * @param mode
     * @return
     */
    public boolean enableMode(Mode mode) {
        if (mode == null || mode.getName() == null) {
            return false;
        }

        // replaces a mode of the same name instead of stacking a second copy
        modes.put(mode.getName(), mode);
        return true;
    }

    /**
     * Disable a mode on the player
     *
     * @param mode
     * @return
     */
    public boolean disableMode(Mode mode) {
        if (mode == null || mode.getName() == null) {
            return false;
        }

        // by name: the caller may hold a different instance of the same mode
        return modes.remove(mode.getName()) != null;
    }

    /**
     * Disable all modes enabled by the player
     *
     * @return
     */
    public void disableAllModes() {
        modes.clear();
    }

    /**
     * Check if the player has an action
     *
     * @param name
     * @return
     */
    public boolean hasAction(String name) {
        return actions.containsKey(name);
    }

    /**
     * Get the action represented by the name
     *
     * @param name
     * @return
     */
    public Action getAction(String name) {
        return actions.get(name);
    }

    /**
     * Add an action
     *
     * @param action
     * @return
     */
    public boolean addAction(Action action) {
        if (action == null || action.getName() == null) {
            return false;
        }

        actions.put(action.getName(), action);
        return true;
    }

    /**
     * Remove an action
     *
     * @param action
     * @return
     */
    public boolean removeAction(Action action) {
        // callers pass the result of getAction() straight in (the fix module
        // does), and that answers null when the action is already gone: the
        // dereference threw an NPE out of a click handler
        if (action == null || action.getName() == null) {
            return false;
        }

        actions.remove(action.getName());
        return true;
    }

    /**
     * Remove all actions
     */
    public void removeAllActions() {
        actions.clear();
    }

    /**
     * Retrieve a Mode object for a player
     *
     * @param name
     * @return
     */
    public Mode getMode(String name) {
        if (name == null) {
            return null;
        }

        return modes.get(name);
    }

    /**
     * Check if the player has the given mode
     *
     * @param name
     * @return
     */
    public boolean hasMode(String name) {
        return getMode(name) != null;
    }

    /**
     * @return the Set of modes the player has activated
     */
    public Set<Mode> getModes() {
        return new HashSet<Mode>(modes.values());
    }

    /**
     * @return the Set of actions the player has
     */
    public Map<String, Action> getActions() {
        return new HashMap<String, Action>(actions);
    }

    /**
     * @return a Set containing all of the action names
     */
    public Set<String> getActionNames() {
        return new HashSet<String>(actions.keySet());
    }

    /**
     * @return the set of protections the player can temporarily access
     */
    public Set<Protection> getAccessibleProtections() {
        return new HashSet<Protection>(accessibleProtections);
    }

    /**
     * Add an accessible protection for the player
     *
     * @param protection
     * @return
     */
    public boolean addAccessibleProtection(Protection protection) {
        return accessibleProtections.add(protection);
    }

    /**
     * Remove an accessible protection from the player
     *
     * @param protection
     * @return
     */
    public boolean removeAccessibleProtection(Protection protection) {
        return accessibleProtections.remove(protection);
    }

    /**
     * Remove all accessible protections
     */
    public void removeAllAccessibleProtections() {
        accessibleProtections.clear();
    }

    /**
     * Create a History object that is attached to this protection
     *
     * @return
     */
    public History createHistoryObject() {
        History history = new History();

        // store the UUID, matching what protection rows and lookups use. The
        // player column is nullable and an owner-less row is what the display
        // code already handles, so a wrapper without a player gets null here
        // instead of a NullPointerException out of the history bookkeeping.
        String name = getName();
        history.setPlayer(name != null ? UUIDRegistry.toStorageKey(name) : null);
        history.setStatus(History.Status.INACTIVE);

        return history;
    }

    /**
     * Send a locale to the player
     *
     * @param key
     * @param args
     */
    public void sendLocale(String key, Object... args) {
        // a wrapper without a player has nobody to send to; LWC.sendLocale()
        // dereferences the sender when it looks for an event
        if (player == null) {
            return;
        }

        lwc.sendLocale(player, key, args);
    }

    /**
     * Get the player's history
     *
     * @return
     */
    public List<History> getRelatedHistory() {
        String key = storageKey();

        // a wrapper without a player (or one whose name is not readable yet on
        // 1.7.10) has no history at all; passing null to the database threw an
        // NPE out of /lwc history
        if (key == null || key.trim().isEmpty() || lwc.getPhysicalDatabase() == null) {
            return new ArrayList<History>();
        }

        return lwc.getPhysicalDatabase().loadHistory(key);
    }

    /**
     * Get the player's history for a given page
     *
     * @param page
     * @return
     */
    public List<History> getRelatedHistory(int page) {
        // the page comes from a command line: "/lwc history 0" and
        // "/lwc history 200000000" used to produce a negative (or overflowed)
        // SQL offset here, exactly like the code in HistoryModule did before it
        // was fixed - this copy kept the old maths
        if (page < 1) {
            page = 1;
        }

        long offset = (long) (page - 1) * HistoryModule.ITEMS_PER_PAGE;

        if (offset > Integer.MAX_VALUE) {
            return new ArrayList<History>();
        }

        String key = storageKey();

        if (key == null || key.trim().isEmpty() || lwc.getPhysicalDatabase() == null) {
            return new ArrayList<History>();
        }

        return lwc.getPhysicalDatabase().loadHistory(key, (int) offset, HistoryModule.ITEMS_PER_PAGE);
    }

    /**
     * The player name used to look up history rows.
     * <p/>
     * Kept in one place because the history queries refuse a null: a wrapper
     * built through {@code wrapPlayer()} around a sender that has since gone
     * offline (<code>getBukkitPlayer() == null</code>) used to hand null to
     * {@code loadHistory()}, which split it up as a player name and threw an
     * NPE out of /lwc history.
     *
     * @return the name, or null when there is no player behind this wrapper
     */
    private String storageKey() {
        return player != null ? player.getName() : null;
    }

    /**
     * Get the player's history pertaining to the type
     *
     * @param type
     * @return
     */
    public List<History> getRelatedHistory(History.Type type) {
        List<History> related = new ArrayList<History>();

        for (History history : getRelatedHistory()) {
            if (history.getType() == type) {
                related.add(history);
            }
        }

        return related;
    }

    public void sendMessage(String s) {
        // messages are queued from modules and async tasks; the player can be
        // gone by then, and CommandSender is an interface any plugin can use
        if (player != null) {
            player.sendMessage(s);
        }
    }

    public void sendMessage(String[] s) {
        for (String _s : s) {
            sendMessage(_s);
        }
    }

    public Server getServer() {
        return player != null ? player.getServer() : null;
    }

    public boolean isPermissionSet(String s) {
        return player != null && player.isPermissionSet(s);
    }

    public boolean isPermissionSet(Permission permission) {
        return player != null && player.isPermissionSet(permission);
    }

    public boolean hasPermission(String s) {
        // a wrapper without a player has no permissions: answering true here
        // would let every check pass
        return player != null && player.hasPermission(s);
    }

    public boolean hasPermission(Permission permission) {
        return player != null && player.hasPermission(permission);
    }

    public PermissionAttachment addAttachment(Plugin plugin, String s, boolean b) {
        return player != null ? player.addAttachment(plugin, s, b) : null;
    }

    public PermissionAttachment addAttachment(Plugin plugin) {
        return player != null ? player.addAttachment(plugin) : null;
    }

    public PermissionAttachment addAttachment(Plugin plugin, String s, boolean b, int i) {
        return player != null ? player.addAttachment(plugin, s, b, i) : null;
    }

    public PermissionAttachment addAttachment(Plugin plugin, int i) {
        return player != null ? player.addAttachment(plugin, i) : null;
    }

    public void removeAttachment(PermissionAttachment permissionAttachment) {
        if (player != null) {
            player.removeAttachment(permissionAttachment);
        }
    }

    public void recalculatePermissions() {
        if (player != null) {
            player.recalculatePermissions();
        }
    }

    public Set<PermissionAttachmentInfo> getEffectivePermissions() {
        if (player == null) {
            return new HashSet<PermissionAttachmentInfo>();
        }

        Set<PermissionAttachmentInfo> permissions = player.getEffectivePermissions();

        return permissions != null ? permissions : new HashSet<PermissionAttachmentInfo>();
    }

    public boolean isOp() {
        return player != null && player.isOp();
    }

    public void setOp(boolean b) {
        if (player != null) {
            player.setOp(b);
        }
    }
}
