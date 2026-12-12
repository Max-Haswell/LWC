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

import com.griefcraft.cache.ProtectionCache;
import com.griefcraft.lwc.LWC;
import com.griefcraft.scripting.ModuleException;
import com.griefcraft.scripting.event.LWCProtectionRemovePostEvent;
import com.griefcraft.util.Colors;
import com.griefcraft.util.ProtectionFinder;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.TimeUtil;
import com.griefcraft.util.UUIDRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class Protection {

    /**
     * The protection type
     *
     * <p>Ordering <b>must NOT change</b> as ordinal values are used</p>
     */
    public enum Type {

        /**
         * The protection is usable by anyone; the most common use would include community chests
         * where anyone can use the chest but no one should be able to protect as their own.
         */
        PUBLIC,

        /**
         * The owner (and anyone else) must enter a set password entered onto the chest in order
         * to be able to access it. Entering the correct password allows them to use the chest
         * until they log out or the protection is removed.
         */
        PASSWORD,

        /**
         * The protection is only usable by the player who created it. Further access can be
         * given to players, groups, and even more specific entities
         * such as Towns in the "Towny" plugin, or access lists via the "Lists" plugin
         */
        PRIVATE,

        /**
         * Reserved / unused, to keep ordinal order
         */
        RESERVED1,

        /**
         * Reserved / unused, to keep ordinal order
         */
        RESERVED2,

        /**
         * Allows players to deposit items into
         */
        DONATION;

        /**
         * Match a protection type using its string form
         *
         * @param text
         * @return
         */
        public static Type matchType(String text) {
            for (Type type : values()) {
                if (type.toString().equalsIgnoreCase(text)) {
                    return type;
                }
            }

            throw new IllegalArgumentException("No Protection Type found for given type: " + text);
        }

    }

    /**
     * All of the history items associated with this protection
     */
    // A Protection is cached and then read from several threads: the backup
    // restore and the admin cleanup run asynchronously and walk the history of
    // the protections they touch, while the main thread adds a History to it
    // whenever a protection is created or destroyed. A plain HashSet resized
    // under a reader either loses entries or throws
    // ConcurrentModificationException, and getRelatedHistory() handed that very
    // set out (wrapped, not copied), so the exception surfaced in the caller's
    // loop.
    private final Set<History> historyCache =
            Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<History, Boolean>());

    /**
     * TRUE once the history of this protection has been read from the database.
     * <p/>
     * {@link #getRelatedHistory()} used to load lazily on {@code historyCache.isEmpty()},
     * and a protection with no history rows at all (history logging was off when
     * it was created, or every row was purged) never stops being empty: every
     * single save of that protection - i.e. every open, every password change,
     * every owner change - ran {@code SELECT * FROM history WHERE protectionId = ?}
     * only to find nothing. On a server with logging disabled that was one extra
     * query per interaction, forever.
     */
    private volatile boolean historyLoaded = false;

    /**
     * List of the permissions rights for the protection
     */
    private final Set<Permission> permissions = new HashSet<Permission>();

    /**
     * List of flags enabled on the protection
     */
    private final Map<Flag.Type, Flag> flags = new HashMap<Flag.Type, Flag>();

    /**
     * The block id
     */
    private int blockId;

    /**
     * The password for the chest
     */
    private String password;

    /**
     * JSON data for the protection
     */
    private final JSONObject data = new JSONObject();

    /**
     * Unique id (in sql)
     */
    private int id;

    /**
     * The owner of the chest
     */
    private String owner;

    /**
     * The protection type
     */
    private Type type;

    /**
     * The world the protection is in
     */
    private String world;

    /**
     * UUID of the entity this protection covers, or null for a block
     * protection. See docs/entity-protections.md.
     */
    private String entity;

    /**
     * The x coordinate
     */
    private int x;

    /**
     * The y coordinate
     */
    private int y;

    /**
     * The z coordinate
     */
    private int z;

    /**
     * The timestamp of when the protection was last accessed
     */
    private long lastAccessed;

    /**
     * The time the protection was created
     */
    private String creation;

    /**
     * Immutable flag for the protection. When removed, this bool is switched to true and any setters
     * will no longer work. However, everything is still intact and in memory at this point (for now.)
     */
    private boolean removed = false;

    /**
     * If the protection is pending removal. Only used internally.
     */
    private boolean removing = false;

    /**
     * True when the protection has been modified and should be saved
     */
    private boolean modified = false;

    /**
     * The protection finder used to find this protection
     */
    private ProtectionFinder finder;

    /**
     * The block the protection is at. Saves world calls and allows better concurrency.
     * <p/>
     * Volatile because the cache is shared: the block is filled in on the main
     * thread and read from redstone/hopper/async callers, and the coordinate
     * setters clear it from yet another one. The clear has to be seen by the
     * same readers that would otherwise keep using the old block.
     */
    private volatile Block cachedBlock;

    @Override
    public boolean equals(Object object) {
        // a protection with no owner (an entity protection created before the
        // owner was resolved, a hand-edited row) was not even equal to itself:
        // "owner != null" made every comparison answer false. The identity case
        // has to be first, whatever the fields hold.
        if (this == object) {
            return true;
        }

        if (!(object instanceof Protection)) {
            return false;
        }

        Protection other = (Protection) object;

        return id == other.id && x == other.x && y == other.y && z == other.z
                && (owner == null ? other.owner == null : owner.equals(other.owner))
                && (world == null ? other.world == null : world.equals(other.world));
    }

    @Override
    public int hashCode() {
        int hash = 17;

        // the identifier is normally unique, but in SQLite ids may be quickly reused so we use other data
        hash *= 37 + id;

        // coordinates
        hash *= 37 + x;
        hash *= 37 + y;
        hash *= 37 + z;

        // "creation" used to be mixed in here and NOT in equals(): two objects
        // that equals() calls equal could land in different hash buckets, so a
        // map or set (the protection cache is a LinkedHashMap) stored both.
        // Only fields that equals() looks at may go in here.
        return hash;
    }

    /**
     * Convert the protection to use UUIDs
     *
     * @return true if the protection required conversion and conversions were done
     */
    public boolean convertPlayerNamesToUUIDs() {
        if (!needsUUIDConversion()) {
            return false;
        }

        boolean res = false;

        if (!UUIDRegistry.isValidUUID(owner)) {
            UUID uuid = UUIDRegistry.getUUID(owner);

            if (uuid != null) {
                setOwner(uuid.toString());
                res = true;
            }
        }

        for (Permission permission : permissions) {
            if (permission.getType() == Permission.Type.PLAYER && !UUIDRegistry.isValidUUID(permission.getName())) {
                UUID uuid = UUIDRegistry.getUUID(permission.getName());

                if (uuid != null) {
                    permission.setName(uuid.toString());
                    modified = true;
                    res = true;
                }
            }
        }

        return res;
    }

    /**
     * Check if this protection requires conversion from plain player names to UUIDs
     *
     * @return true if the protection requires conversion
     */
    public boolean needsUUIDConversion() {
        if (!UUIDRegistry.isValidUUID(owner)) {
            return true;
        }

        for (Permission permission : permissions) {
            if (permission.getType() == Permission.Type.PLAYER && !UUIDRegistry.isValidUUID(permission.getName())) {
                return true;
            }
        }

        return false;
    }

    /**
     * Get a formatted version of the owner's name. If the owner is a UUID and the UUID is unknown, then
     * "Unknown (uuid)" will be returned.
     *
     * @return
     */
    public String getFormattedOwnerPlayerName() {
        return UUIDRegistry.formatPlayerName(owner);
    }

    /**
     * Encode the AccessRights to JSON
     *
     * @return
     */
    public void encodeRights() {
        // create the root
        JSONArray root = new JSONArray();

        // add all of the permissions to the root
        for (Permission permission : permissions) {
            if (permission != null) {
                root.add(permission.encodeToJSON());
            }
        }

        data.put("rights", root);
    }

    /**
     * Encode the protection flags to JSON
     */
    public void encodeFlags() {
        JSONArray root = new JSONArray();

        for (Flag flag : flags.values()) {
            if (flag != null) {
                root.add(flag.getData());
            }
        }

        data.put("flags", root);
    }

    /**
     * Ensure a history object is located in our cache
     *
     * @param history
     */
    public void checkHistory(History history) {
        if (!historyCache.contains(history)) {
            historyCache.add(history);
        }
    }

    /**
     * Check if a player has owner access to the protection
     *
     * @param player
     * @return
     */
    public boolean isOwner(Player player) {
        LWC lwc = LWC.getInstance();

        if (isRealOwner(player)) {
            return true;
        } else {
            return lwc.isAdmin(player);
        }
    }

    /**
     * Check if a player is the real owner to the protection
     *
     * @param player
     * @return
     */
    public boolean isRealOwner(Player player) {
        if (player == null || owner == null) {
            return false;
        }

        if (UUIDRegistry.isValidUUID(owner)) {
            // UUID.fromString() only accepts the dashed form, while
            // isValidUUID() accepts both - so an owner stored undashed (rows
            // written by tools and older builds) used to throw
            // IllegalArgumentException right here, inside the per-interaction
            // ownership check. Every other place that parses an owner goes
            // through normalizeUUID() first.
            String normalised = UUIDRegistry.normalizeUUID(owner);

            try {
                return UUID.fromString(normalised).equals(player.getUniqueId());
            } catch (IllegalArgumentException e) {
                // cannot happen with a valid UUID, but an ownership check must
                // never throw: fall back to the name comparison below
                return normalised.equalsIgnoreCase(player.getName());
            }
        } else {
            return owner.equalsIgnoreCase(player.getName());
        }
    }

    /**
     * Create a History object that is attached to this protection
     *
     * @return
     */
    public History createHistoryObject() {
        History history = new History();

        history.setProtectionId(id);
        history.setProtection(this);
        history.setStatus(History.Status.INACTIVE);
        history.setX(x);
        history.setY(y);
        history.setZ(z);

        // add it to the cache
        historyCache.add(history);

        return history;
    }

    /**
     * @return the related history for this protection, which is immutable
     */
    public Set<History> getRelatedHistory() {
        // read the database's history once, and remember that we did - an empty
        // answer is an answer, otherwise every later call queried again
        if (!historyLoaded) {
            historyLoaded = true;
            historyCache.addAll(loadHistory());
        }

        // a snapshot, not a view: the set is written from other threads, and a
        // view over it would still change (or break) while the caller iterates
        return Collections.unmodifiableSet(new HashSet<History>(historyCache));
    }

    /**
     * Read this protection's history rows from the database.
     * <p/>
     * Split out so the lazy load in {@link #getRelatedHistory()} can be driven
     * without a database.
     *
     * @return the rows, never null
     */
    protected List<History> loadHistory() {
        // callers run from the interaction path and from the flush thread; with
        // the database gone (reload, disable, failed startup) there are simply no
        // rows to read
        if (LWC.getInstance().getPhysicalDatabase() == null) {
            return new ArrayList<History>();
        }

        return LWC.getInstance().getPhysicalDatabase().loadHistory(this);
    }

    /**
     * Get the related history for this protection using the given type
     *
     * @param type
     * @return
     */
    public List<History> getRelatedHistory(History.Type type) {
        List<History> matches = new ArrayList<History>();
        Set<History> relatedHistory = getRelatedHistory();

        for (History history : relatedHistory) {
            if (history.getType() == type) {
                matches.add(history);
            }
        }

        return matches;
    }

    /**
     * Check if a flag is enabled
     *
     * @param type
     * @return
     */
    public boolean hasFlag(Flag.Type type) {
        return flags.containsKey(type);
    }

    /**
     * Get the enabled flag for the corresponding type
     *
     * @param type
     * @return
     */
    public Flag getFlag(Flag.Type type) {
        return flags.get(type);
    }

    /**
     * Add a flag to the protection
     *
     * @param flag
     * @return
     */
    public boolean addFlag(Flag flag) {
        if (removed || flag == null) {
            return false;
        }

        if (!flags.containsKey(flag.getType())) {
            flags.put(flag.getType(), flag);
            modified = true;
            return true;
        }

        return false;
    }

    /**
     * Remove a flag from the protection
     *
     * @param flag
     * @return
     */
    public void removeFlag(Flag flag) {
        // addFlag() refuses a null and answers false; this one dereferenced it.
        // The caller is /lwc flag <name> off (BaseFlagModule), which builds a
        // Flag from the name it read - but the flag is also part of the public
        // API, and a null there threw out of the middle of the command after the
        // event had already been cancelled.
        if (removed || flag == null || flag.getType() == null) {
            return;
        }

        // only a real change counts as one: marking the protection modified for
        // a flag it does not have queued a database write on every command
        if (flags.remove(flag.getType()) != null) {
            this.modified = true;
        }
    }

    /**
     * Check if the entity + permissions type exists, and if so return the rights (-1 if it does not exist)
     *
     * @param type
     * @param name
     * @return the permissions the player has
     */
    public Permission.Access getAccess(String name, Permission.Type type) {
        // a player can briefly have no name right after joining on 1.7.10, and
        // the permission entries themselves can come from a hand-edited row.
        // equalsIgnoreCase(null) throws, and this runs inside every access
        // check, so answer the safe way instead.
        if (name == null || type == null) {
            return Permission.Access.NONE;
        }

        for (Permission permission : permissions) {
            if (permission.getType() == type && name.equalsIgnoreCase(permission.getName())) {
                return permission.getAccess();
            }
        }

        return Permission.Access.NONE;
    }

    /**
     * @return the list of permissions
     */
    public List<Permission> getPermissions() {
        return Collections.unmodifiableList(new ArrayList<Permission>(permissions));
    }

    /**
     * Remove temporary permissions rights from the protection
     */
    public void removeTemporaryPermissions() {
        Iterator<Permission> iter = permissions.iterator();

        while (iter.hasNext()) {
            Permission permission = iter.next();

            if (permission.isVolatile()) {
                iter.remove();
            }
        }
    }

    /**
     * Add an permission to the protection
     *
     * @param permission
     */
    public void addPermission(Permission permission) {
        if (removed || permission == null) {
            return;
        }

        // remove any other rights with the same identity
        removePermissions(permission.getName(), permission.getType());

        // now we can safely add it
        permissions.add(permission);
        modified = true;
    }

    /**
     * Remove permissions from the protection that match a name AND type
     *
     * @param name
     * @param type
     */
    public void removePermissions(String name, Permission.Type type) {
        if (removed || name == null) {
            return;
        }

        // Case insensitive, the same way getAccess() matches: with a plain
        // equals(), "/cmodify - notches" left the entry added as "Notches"
        // in place - the admin saw nothing happen while the removed player
        // kept their access.
        boolean all = name.equals("*");
        Iterator<Permission> iter = permissions.iterator();

        while (iter.hasNext()) {
            Permission permission = iter.next();

            if ((all || name.equalsIgnoreCase(permission.getName())) && permission.getType() == type) {
                iter.remove();
                modified = true;
            }
        }
    }

    /**
     * Remove all of the permissions
     */
    public void removeAllPermissions() {
        permissions.clear();
        modified = true;
    }

    /**
     * Checks if the protection has the correct block in the world
     *
     * @return
     */
    public boolean isBlockInWorld() {
        // An entity protection has a position but no block behind it: the
        // entity may have been moved a little, and comparing block ids would
        // make every such protection look corrupted (the caller then deletes
        // it). Entity protections are validated by their UUID instead; see
        // Protection.isEntityPresent().
        if (isEntityProtection()) {
            return true;
        }

        int storedBlockId = getBlockId();
        Block block = getBlock();

        // getBlock() answers null when the world of the protection is not
        // loaded (an unloaded world, or a lookup during startup). The
        // dereference below then threw a NullPointerException out of a plain
        // "is this protection still valid?" check.
        //
        // The answer must be TRUE, not false: both callers delete the row when
        // this returns false, so answering "corrupted" for a world that merely
        // is not loaded right now would delete every lock in it. Nothing can be
        // validated without the world, so the protection is left alone.
        if (block == null) {
            return true;
        }

        // A block placed by a mod has no Material, and switching on null threw
        // a NullPointerException for every lookup in range. Worse, the caller
        // treats a false result as a corrupted protection and deletes it, so on
        // a modded server a protected block could silently lose its protection
        // (#559, #596). Compare the numeric ids instead: that is all such a
        // block has anyway.
        if (block.getType() == null) {
            return storedBlockId == block.getTypeId();
        }

        switch (block.getType()) {
            case FURNACE:
            case BURNING_FURNACE:
                return storedBlockId == Material.FURNACE.getId() || storedBlockId == Material.BURNING_FURNACE.getId();

            case STEP:
            case DOUBLE_STEP:
                    return storedBlockId == Material.STEP.getId() || storedBlockId == Material.DOUBLE_STEP.getId();

            default:
                return storedBlockId == block.getTypeId();
        }
    }

    public JSONObject getData() {
        return data;
    }

    public int getBlockId() {
        return blockId;
    }

    public String getPassword() {
        return password;
    }

    public String getCreation() {
        return creation;
    }

    public int getId() {
        return id;
    }

    public String getOwner() {
        return owner;
    }

    public Type getType() {
        return type;
    }

    public String getWorld() {
        return world;
    }

    /**
     * The entity this protection covers, or null if it protects a block
     *
     * @return entity UUID as a string
     */
    public String getEntity() {
        return entity;
    }

    /**
     * @param entity entity UUID, or null for a block protection
     */
    public void setEntity(String entity) {
        this.entity = entity;
        modified = true;
    }

    /**
     * Is this protection attached to an entity (item frame, painting, chest in
     * a minecart) rather than to a block?
     *
     * @return TRUE if an entity is covered
     */
    public boolean isEntityProtection() {
        return entity != null && !entity.trim().isEmpty();
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public long getLastAccessed() {
        return lastAccessed;
    }

    public void setBlockId(int blockId) {
        if (removed) {
            return;
        }

        this.blockId = blockId;
        this.modified = true;
    }

    public void setPassword(String password) {
        if (removed) {
            return;
        }

        this.password = password;
        this.modified = true;
    }

    public void setCreation(String creation) {
        if (removed) {
            return;
        }

        this.creation = creation;
        this.modified = true;
    }

    public void setId(int id) {
        if (removed) {
            return;
        }

        this.id = id;
        this.modified = true;
    }

    public void setOwner(String owner) {
        if (removed) {
            return;
        }

        this.owner = owner;
        this.modified = true;
    }

    public void setType(Type type) {
        if (removed) {
            return;
        }

        this.type = type;
        this.modified = true;
    }

    public void setWorld(String world) {
        if (removed) {
            return;
        }

        this.world = world;
        // the block is cached by coordinates: moving the protection to another
        // world left the old Block behind and every getBlock() caller kept
        // working on it (which is how a protection "moved" by a double chest
        // split still read the destroyed half)
        this.cachedBlock = null;
        this.modified = true;
    }

    public void setX(int x) {
        if (removed) {
            return;
        }

        this.x = x;
        this.cachedBlock = null;
        this.modified = true;
    }

    public void setY(int y) {
        if (removed) {
            return;
        }

        this.y = y;
        this.cachedBlock = null;
        this.modified = true;
    }

    public void setZ(int z) {
        if (removed) {
            return;
        }

        this.z = z;
        this.cachedBlock = null;
        this.modified = true;
    }

    public void setLastAccessed(long lastAccessed) {
        if (removed) {
            return;
        }

        this.lastAccessed = lastAccessed;
        this.modified = true;
    }

    /**
     * Sets the protection finder used to create this protection
     *
     * @param finder
     */
    public void setProtectionFinder(ProtectionFinder finder) {
        this.finder = finder;
    }

    /**
     * Gets the protection finder used the create this protection
     *
     * @return the ProtectionFinder used to create this protection
     */
    public ProtectionFinder getProtectionFinder() {
        return finder;
    }

    /**
     * Mark the protection as loaded from the database.
     * <p/>
     * {@code PhysDB.resolveProtection()} fills the object through the regular
     * setters, and every one of them sets {@code modified = true}. A protection
     * that was merely <i>read</i> therefore counted as changed, and
     * {@code saveNow()} wrote it straight back - once per interaction with the
     * protection, with nothing different from what was on disk. A load is not a
     * change.
     */
    public void markClean() {
        this.modified = false;
    }

    /**
     * Remove the protection from the database
     */
    public void remove() {
        if (removed) {
            return;
        }

        LWC lwc = LWC.getInstance();
        removeTemporaryPermissions();

        // we're removing it, so assume there are no changes
        modified = false;
        removing = true;

        // broadcast the removal event
        // we broadcast before actually removing to give them a chance to use any password that would be removed otherwise
        //
        // A module that throws here must not abort the removal: the mark-remove,
        // the history status update and the database/cache cleanup below are
        // what keeps the server consistent. Without this catch the failure
        // propagated out of the destroy/remove command and left the protection
        // in the database and the cache as a ghost, with its related history
        // transactions still ACTIVE. The failure is still reported - the event
        // loader logs the module that threw - but the removal must go on.
        try {
            lwc.getModuleLoader().dispatchEvent(new LWCProtectionRemovePostEvent(this));
        } catch (ModuleException e) {
            lwc.log("a module threw while handling the removal event for protection " + id + ": " + e.getMessage());
        }

        // mark related transactions as inactive
        for (History history : getRelatedHistory(History.Type.TRANSACTION)) {
            if (history.getStatus() != History.Status.ACTIVE) {
                continue;
            }

            history.setStatus(History.Status.INACTIVE);
        }

        // ensure all history objects for this protection are saved
        checkAndSaveHistory();

        // make the protection immutable
        removed = true;

        // and now finally remove it from the database
        //
        // Both handles are null during a reload and after a dispose(): the
        // dereference below threw out of /lwc remove, so the protection stayed in
        // the cache and on the server as a ghost - and the player was told
        // nothing. The cache entry is dropped either way.
        if (lwc.getDatabaseThread() != null) {
            lwc.getDatabaseThread().removeProtection(this);
        }

        if (lwc.getPhysicalDatabase() != null) {
            lwc.getPhysicalDatabase().removeProtection(id);
        }

        removeCache();
    }

    /**
     * Remove the protection from cache
     */
    public void removeCache() {
        LWC lwc = LWC.getInstance();
        lwc.getProtectionCache().removeProtection(this);
        radiusRemoveCache();
    }

    /**
     * Remove blocks around the protection in a radius of 3, to account for broken known / null blocks
     */
    public void radiusRemoveCache() {
        ProtectionCache cache = LWC.getInstance().getProtectionCache();

        for (int x = -3; x <= 3; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -3; z <= 3; z++) {
                    String cacheKey = world + ":" + (this.x + x) + ":" + (this.y + y) + ":" + (this.z + z);

                    // get the protection for that entry
                    Protection protection = cache.getProtection(cacheKey);

                    // the ifnull compensates for the block being in the null cache. It will remove it from that.
                    if ((protection != null && id == protection.getId()) || protection == null) {
                        cache.remove(cacheKey);
                    }
                }
            }
        }
    }

    /**
     * Queue the protection to be saved
     */
    public void save() {
        if (removed) {
            return;
        }

        // the queue thread is null between LWC.destruct() and the next load(),
        // and after a startup that never got as far as creating it; every open of
        // a protected chest queues a save, so the dereference threw out of the
        // interaction handler
        if (LWC.getInstance().getDatabaseThread() == null) {
            return;
        }

        LWC.getInstance().getDatabaseThread().addProtection(this);
    }

    /**
     * Force a protection update to the live database
     */
    public void saveNow() {
        if (removed) {
            return;
        }

        // encode JSON objects
        encodeRights();
        encodeFlags();

        // only save the protection if it was modified
        if (modified && !removing && LWC.getInstance().getPhysicalDatabase() != null) {
            LWC.getInstance().getPhysicalDatabase().saveProtection(this);
        }

        // check the cache for history updates
        checkAndSaveHistory();
    }

    /**
     * Saves any of the history items for the Protection that have been modified
     */
    public void checkAndSaveHistory() {
        if (removed) {
            return;
        }

        for (History history : getRelatedHistory()) {
            // if the history object was modified we need to save it
            if (history.wasModified()) {
                history.saveNow();
            }
        }
    }

    /**
     * @return the key used for the protection cache
     */
    public String getCacheKey() {
        return world + ":" + x + ":" + y + ":" + z;
    }

    /**
     * @return the Bukkit world the protection should be located in
     */
    public World getBukkitWorld() {
        if (world == null || world.isEmpty()) {
            // the "default" world only exists while the server has worlds
            // loaded: during shutdown / a reload of LWC the list is empty and
            // get(0) threw IndexOutOfBoundsException out of a plain getter
            List<World> worlds = Bukkit.getServer().getWorlds();

            if (worlds == null || worlds.isEmpty()) {
                return null;
            }

            return worlds.get(0);
        }

        return Bukkit.getServer().getWorld(world);
    }

    /**
     * @return the Bukkit Player object of the owner
     */
    public Player getBukkitOwner() {
        // the owner column holds a UUID for every protection created since 2015,
        // and getPlayer(String) only understands a player name, so a UUID owner
        // always resolved to null. That silently disabled owner discounts in
        // LWC-Economy and made the moderator check treat the owner as unknown.
        if (UUIDRegistry.isValidUUID(owner)) {
            try {
                Player player = Bukkit.getServer().getPlayer(UUID.fromString(UUIDRegistry.normalizeUUID(owner)));

                if (player != null) {
                    return player;
                }
            } catch (IllegalArgumentException e) {
                // fall through to the name lookup
            }
        }

        // the owner may still be stored as a name (rows written by old builds)
        return Bukkit.getServer().getPlayer(owner);
    }

    /**
     * @return the block representing the protection in the world
     */
    public Block getBlock() {
        if (cachedBlock != null) {
            return cachedBlock;
        }

        World world = getBukkitWorld();

        if (world == null) {
            return null;
        }

        cachedBlock = world.getBlockAt(x, y, z);
        return cachedBlock;
    }

    /**
     * @return
     */
    @Override
    public String toString() {
        // format the flags prettily
        String flagStr = "";

        for (Flag flag : flags.values()) {
            // a hand-edited row can hold a null entry in the flag map
            if (flag != null) {
                flagStr += flag.toString() + ",";
            }
        }

        if (flagStr.endsWith(",")) {
            flagStr = flagStr.substring(0, flagStr.length() - 1);
        }

        // format the last accessed time.
        // lastAccessed is a timestamp, so this is the time since then - the old
        // call subtracted it and handed the *duration* to a method that expects
        // an epoch timestamp, and the duration was then treated as one more
        // subtraction, i.e. two years read as "729 days".
        String lastAccessed;

        if (this.lastAccessed <= 0) {
            lastAccessed = "Not yet known";
        } else {
            long elapsed = (System.currentTimeMillis() / 1000L) - this.lastAccessed;
            lastAccessed = TimeUtil.durationToString(elapsed > 0 ? elapsed : 0) + " ago";
        }

        return String.format("%s %s" + Colors.White + " " + Colors.Green + "Id=%d Owner=%s Location=[%s %d,%d,%d] Created=%s Flags=%s LastAccessed=%s", typeToString(), (blockId > 0 ? (LWC.materialToString(blockId)) : "Not yet cached"), id, owner, world, x, y, z, creation, flagStr, lastAccessed);
    }

    /**
     * @return string representation of the protection type
     */
    public String typeToString() {
        // the type column is a number, and a row restored from a build with
        // more types (or hand-edited) leaves this null: toString() on it threw
        // out of every message that named the protection (enforceAccess,
        // /lwc admin find, the destroy notice)
        return type != null ? StringUtil.capitalizeFirstLetter(type.toString()) : "Unknown";
    }

    /**
     * Updates the protection in the protection cache
     */
    @Deprecated
    public void update() {
        throw new UnsupportedOperationException("Protection.update() is no longer necessary!");
    }

}
