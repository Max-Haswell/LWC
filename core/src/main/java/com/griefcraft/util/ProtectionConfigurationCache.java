package com.griefcraft.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The "block/data/node -&gt; value" memo behind
 * {@code LWC.resolveProtectionConfiguration(...)}.
 * <p/>
 * Not a bare map, because the two variants the code has used both fail here:
 * a {@link java.util.HashMap} is written from the async cleanup task while the
 * main thread reads it (map corruption, {@code ConcurrentModificationException}
 * inside a player's click), and a {@link ConcurrentHashMap} refuses a null value
 * with a {@code NullPointerException} - which is exactly what a block that is not
 * protectable resolves to, since the shipped core.yml has no
 * {@code protections.enabled} key at all. Either way the exception left
 * {@code isProtectable()} and the player's Interact and InventoryOpen events
 * failed.
 * <p/>
 * "No value" is stored as an explicit marker instead of null, so a miss costs one
 * configuration lookup per block, not one per click.
 */
public class ProtectionConfigurationCache {

    /**
     * Stored for "the configuration did not define this key".
     */
    static final String UNSET = "\u0000unset";

    /**
     * A lookup that never touches the configuration, for a caller that only
     * wants to read an already memoised key.
     */
    public static final Lookup NONE = new Lookup() {
        public String lookup() {
            return null;
        }
    };

    private final Map<String, String> values = new ConcurrentHashMap<String, String>();

    /**
     * @param key the block/data/node key
     * @return true if this exact key has been resolved before
     */
    public boolean has(String key) {
        return values.containsKey(key);
    }

    /**
     * Resolve a key through the given lookup and memoise the result, including
     * "the key is not configured".
     *
     * @param key    the block/data/node key
     * @param lookup the configuration lookup
     * @return the resolved value, which is null when the configuration has no such key
     */
    public String resolve(String key, Lookup lookup) {
        String cached = values.get(key);

        if (cached != null) {
            return UNSET.equals(cached) ? null : cached;
        }

        String value = lookup.lookup();
        values.put(key, value == null ? UNSET : value);

        return value;
    }

    /**
     * Drop everything (a configuration reload changes every answer).
     */
    public void clear() {
        values.clear();
    }

    /**
     * @return how many keys are memoised
     */
    public int size() {
        return values.size();
    }

    /**
     * The configuration read behind one key.
     */
    public interface Lookup {
        String lookup();
    }
}
