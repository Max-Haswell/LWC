package com.griefcraft.util;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Locale;

public class UUIDRegistry {

    /**
     * Temporal caches
     */
    // read by the async admin/backup threads as well as by the main thread: a
    // plain HashMap can be corrupted (or throw ConcurrentModificationException)
    // when a name is resolved while another thread reads the cache
    private static final Map<String, PlayerInfo> nameToUUIDCache = new ConcurrentHashMap<String, PlayerInfo>();
    private static final Map<UUID, PlayerInfo> UUIDToNameCache = new ConcurrentHashMap<UUID, PlayerInfo>();

    /**
     * Names the account servers did not know. Kept apart from the maps above
     * because a ConcurrentHashMap cannot hold a null value, and remembering the
     * miss is what keeps a large /cmodify or a migration from asking Mojang
     * about the same unknown name over and over.
     */
    private static final Set<String> unresolvedNames = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    /**
     * UUIDs the account servers did not know (an offline-mode server, or a
     * player who never joined a Mojang account).
     * <p/>
     * The same idea as {@link #unresolvedNames}, in the other direction: without
     * it, every owner column of every protection of such a player went to the
     * web API again - once per message, per history line, on the main thread.
     */
    private static final Set<UUID> unresolvedUUIDs = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());

    static class PlayerInfo {

        private UUID uuid;
        private String name;

        public PlayerInfo(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        public UUID getUUID() {
            return uuid;
        }

        public String getName() {
            return name;
        }
    }

    /**
     * Update the cache with a new UUID/name pair
     *
     * @param uuid
     * @param name
     */
    public static void updateCache(UUID uuid, String name) {
        if (name == null) {
            // the cache is keyed by name: a null one used to be dereferenced by
            // the toLowerCase() below, out of the player's join event
            return;
        }

        PlayerInfo playerInfo = new PlayerInfo(uuid, name);
        String key = name.toLowerCase(Locale.ROOT);

        nameToUUIDCache.put(key, playerInfo);
        unresolvedNames.remove(key);

        if (uuid != null) {
            UUIDToNameCache.put(uuid, playerInfo);
            unresolvedUUIDs.remove(uuid);
        }
    }

    /**
     * Check if a uuid in string form is a valid Java UUID
     *
     * @param uuid
     * @return true if the string is a valid UUID
     */
    public static boolean isValidUUID(String uuid) {
        if (uuid == null) {
            return false;
        }

        // both forms are accepted: history rows written by older builds and
        // hand-edited rows sometimes hold the undashed form
        return uuid.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
                || uuid.matches("[0-9a-fA-F]{32}");
    }

    /**
     * Get the name for the given UUID. If it is not already known, it will be retrieved from the account servers.
     *
     * @param uuid
     * @return
     */
    public static String getName(UUID uuid) {
        if (uuid == null) {
            return null;
        }

        if (UUIDToNameCache.containsKey(uuid)) {
            return UUIDToNameCache.get(uuid).getName();
        }

        if (unresolvedUUIDs.contains(uuid)) {
            return null;
        }

        // First way: if they're on the server already
        Player player = Bukkit.getPlayer(uuid);

        if (player != null) {
            updateCache(uuid, player.getName());
            return player.getName();
        }

        // Second way: if they have been on the server before
        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(uuid);

        if (offlinePlayer != null) {
            // getName() is called three times here and the 1.7.10 implementation
            // can return null, so the two calls after the check could disagree
            // with it (#825). Read it once.
            String offlineName = offlinePlayer.getName();

            if (offlineName != null) {
                updateCache(uuid, offlineName);
                return offlineName;
            }
        }

        // Third way: use the web API
        try {
            Map<UUID, String> results = new NameFetcher(Arrays.asList(uuid)).call();

            // the API answered and did not know this UUID: that is a real
            // negative answer worth remembering (offline-mode servers are one)
            String fetched = results.get(uuid);

            if (fetched == null) {
                unresolvedUUIDs.add(uuid);
                return null;
            }

            // The answer used to be returned and thrown away, so it was never in
            // the cache: every later lookup (each /lwc info, each /lwc history
            // line, each owner column of a protection) went back to the web API
            // for the same UUID, on the main thread. With the timeouts added in
            // 4.6.15 that is a stalled tick rather than a frozen server, but it
            // is still a network round trip per message.
            updateCache(uuid, fetched);

            return fetched;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Get the UUID for the given name. If it is not already known, it will be retrieved from the account servers.
     *
     * @param name
     * @return
     * @throws Exception
     */
    public static UUID getUUID(String name) {
        if (name == null || name.trim().isEmpty()) {
            // every caller reaches this with a value out of the database, and a
            // row with an empty owner (or a name that could not be read) used to
            // throw a NullPointerException out of toStorageKey() - i.e. out of an
            // access check, a /lwc admin find or a limits lookup
            return null;
        }

        String nameLower = name.toLowerCase(Locale.ROOT);

        try {
            // A valid UUID is checked before the caches and before the negative
            // cache below. UUIDs are the values that are stored in the database,
            // so getUUID() is called with them on every lookup; one that was not
            // in the name cache got a network round trip (UUIDFetcher) for the
            // *string form of a UUID*, which is never a name, and a fresh
            // database could therefore block the main thread for seconds.
            if (isValidUUID(name)) {
                // UUID.fromString only accepts the dashed form
                return UUID.fromString(normalizeUUID(name));
            }

            if (unresolvedNames.contains(nameLower)) {
                return null;
            }

            PlayerInfo cached = nameToUUIDCache.get(nameLower);

            if (cached != null) {
                return cached.getUUID();
            }

            if (Bukkit.getOnlineMode()) {
                Map<String, UUID> results;

                try {
                    results = new UUIDFetcher(Arrays.asList(nameLower)).call();
                } catch (Exception e) {
                    // A failed round trip is not "this account does not exist":
                    // Mojang being unreachable, rate limiting the server (429) or
                    // a timeout used to fall into the catch below, which put the
                    // name into the negative cache for the rest of the server's
                    // uptime. Every later lookup for that player then answered
                    // null, so their UUID-owned protections were reported as
                    // "not found" by /lwc admin find, purge and the limits module
                    // until a restart. Retry on the next lookup instead.
                    return null;
                }

                // The returned name is the exact casing; so we need to look for it
                // in the case-insensitive version
                for (String key : results.keySet()) {
                    if (key.equalsIgnoreCase(name)) {
                        UUID uuid = results.get(key);
                        updateCache(uuid, key);
                        return uuid;
                    }
                }
            } else {
                OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(name);

                if (offlinePlayer != null && offlinePlayer.getUniqueId() != null) {
                    if (offlinePlayer.getName() != null) {
                        name = offlinePlayer.getName();
                    }

                    updateCache(offlinePlayer.getUniqueId(), name);
                    return offlinePlayer.getUniqueId();
                }
            }

            // the account servers answered and did not know the name: this is a
            // real negative answer, worth remembering
            unresolvedNames.add(nameLower);
            return null;
        } catch (Exception e) {
            // Anything else (a broken OfflinePlayer, an unexpected runtime
            // failure) is not proof that the account does not exist, so it is
            // NOT remembered: caching it here made one transient failure hide
            // the player for the rest of the server's life.
            return null;
        }
    }

    /**
     * Every spelling that a stored owner/player value may have for this player.
     * <p/>
     * Rows written before the UUID switch hold the name, rows written since hold
     * the UUID, so a lookup has to match both or it silently misses half of a
     * player's protections.
     *
     * @param player a player name or a UUID in string form
     * @return one or two distinct values, never null
     */
    public static String[] storageKeys(String player) {
        String key = toStorageKey(player);

        if (key == null) {
            return new String[]{""};
        }

        if (key.equalsIgnoreCase(player)) {
            return new String[]{key};
        }

        return new String[]{key, player};
    }

    /**
     * Normalise a UUID string to the dashed form Java prints, so the dashed and
     * undashed spellings of the same UUID compare equal in a database lookup.
     *
     * @param uuid
     * @return the dashed form, or the input if it is not a UUID at all
     */
    public static String normalizeUUID(String uuid) {
        if (uuid == null) {
            return null;
        }

        String plain = uuid.replace("-", "");

        if (plain.matches("[0-9a-fA-F]{32}")) {
            return plain.substring(0, 8) + "-" + plain.substring(8, 12) + "-" + plain.substring(12, 16)
                    + "-" + plain.substring(16, 20) + "-" + plain.substring(20);
        }

        return uuid;
    }

    /**
     * Turn whatever a command or a database row holds into the value that is
     * actually stored in an owner/player column.
     * <p/>
     * Protections created before the UUID switch store the player name; every
     * protection created since stores the UUID. Without this helper the two
     * halves of the plugin disagree: the writer stores a UUID and the reader
     * (limits, /lwc admin find, /lwc admin purge, history) looks up the name,
     * so "0 / limit" and an empty listing are reported for an owner that does
     * have protections. Every lookup goes through here instead.
     *
     * @param player a player name or a UUID in string form
     * @return the UUID in string form when it can be resolved, otherwise the input
     */
    public static String toStorageKey(String player) {
        if (player == null) {
            return null;
        }

        if (isValidUUID(player)) {
            return normalizeUUID(player);
        }

        UUID uuid = getUUID(player);

        return uuid != null ? uuid.toString() : player;
    }

    /**
     * Attempts to format a player's name, which can be a name or a UUID. If the owner is a UUID and then
     * UUID is unknown, then "Unknown (uuid)" will be returned.
     *
     * @param name
     * @return
     */
    public static String formatPlayerName(String name) {
        if (isValidUUID(name)) {
            name = normalizeUUID(name);
            String formattedName = getName(UUID.fromString(name));

            if (formattedName == null) {
                return "Unknown (" + name + ")";
            } else {
                return formattedName + " (" + name + ")";
            }
        } else {
            return name;
        }
    }

}
