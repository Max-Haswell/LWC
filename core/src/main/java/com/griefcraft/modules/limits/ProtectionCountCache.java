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

import com.griefcraft.util.UUIDRegistry;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Locale;

/**
 * Cached protection counts used by the limits module, keyed by
 * <code>owner:blockId</code> (block id -1 means "all blocks").
 * <p/>
 * Counting with <code>SELECT COUNT(*)</code> for every block a player places
 * was one of the load sources behind #618, #734 and #795, so the number is kept
 * here and adjusted when a protection appears or disappears.
 * <p/>
 * Both sides have to agree on the key or the cache is never updated and keeps
 * answering with the count it read the first time. That is what used to happen:
 * {@code countProtections()} keyed on the <b>player name</b>, while the
 * registration and removal hooks adjusted entries by the protection's
 * <b>owner</b>, which after the UUID switch is a UUID. Nothing ever matched, so
 * a player stayed at the limit they had when they first placed a block.
 */
public class ProtectionCountCache {

    /**
     * The counts, keyed by <code>owner:blockId</code>
     * <p/>
     * Every method below is synchronized on the instance, and every field is
     * touched only from a synchronized method. The map is a plain HashMap, and
     * it is not only used from the server thread: the bulk commands
     * (<code>/lwc admin clear</code>, <code>/lwc admin cleanup</code>,
     * <code>/lwc admin purge</code>, <code>/lwc admin backup restore</code>) all
     * delete rows in an asynchronous task and then call
     * <code>precache()</code>/<code>refreshProtectionCount()</code>, which
     * invalidates this cache from that task - while the main thread reads and
     * adjusts it on every placed block. Two threads resizing the same HashMap is
     * an infinite loop inside the resize or a lost entry, and a lost entry means
     * a player is checked against a count that no longer exists.
     */
    private final Map<String, Integer> counts = new HashMap<String, Integer>();

    /**
     * The last time an entry was written, keyed by <code>owner:blockId</code>.
     * <p/>
     * The cache has to be bounded: a server with thousands of players kept one
     * entry per owner and block type for the whole uptime, because nothing ever
     * removed them - a leaked count from two years ago was still answered to the
     * limits module. Entries that have not been used for a while are dropped.
     */
    private final Map<String, Long> writtenAt = new HashMap<String, Long>();

    /**
     * How long an entry may sit unused before it is dropped, and how many
     * entries are allowed to accumulate before a sweep happens.
     */
    private static final long IDLE_EXPIRY_MILLISECONDS = 30 * 60 * 1000L;
    private static final int SWEEP_THRESHOLD = 2000;

    /**
     * Drop entries that have not been written for a long time.
     * <p/>
     * Called from the write path only (which holds the instance lock), and only
     * once the map has grown past {@link #SWEEP_THRESHOLD}, so it costs nothing
     * on a quiet server.
     */
    private void expireIdle() {
        if (counts.size() < SWEEP_THRESHOLD) {
            return;
        }

        long deadline = System.currentTimeMillis() - IDLE_EXPIRY_MILLISECONDS;
        Iterator<Map.Entry<String, Long>> entries = writtenAt.entrySet().iterator();

        while (entries.hasNext()) {
            Map.Entry<String, Long> entry = entries.next();

            if (entry.getValue() < deadline) {
                counts.remove(entry.getKey());
                entries.remove();
            }
        }
    }

    /**
     * The canonical spelling of an owner, used as the first half of the key.
     * <p/>
     * {@link UUIDRegistry#normalizeUUID(String)} folds the dashed and undashed
     * spellings of a UUID together, which matters because Minecraft prints the
     * dashed form while some plugins store the plain one.
     *
     * @param owner a player name or a UUID in string form
     * @return the key form of the owner, never null
     */
    public static String cacheOwner(String owner) {
        if (owner == null) {
            return "";
        }

        String normalized = UUIDRegistry.normalizeUUID(owner);

        return normalized.toLowerCase(Locale.ROOT);
    }

    /**
     * Build the cache key for an owner and block id
     *
     * @param owner   the protection owner, a name or a UUID
     * @param blockId the block id, or -1 for all protections
     * @return the cache key
     */
    public static String key(String owner, int blockId) {
        return cacheOwner(owner) + ":" + blockId;
    }

    /**
     * @param owner   the protection owner, a name or a UUID
     * @param blockId the block id, or -1 for all protections
     * @return the cached count, or null if it is not known
     */
    public synchronized Integer get(String owner, int blockId) {
        String cacheKey = key(owner, blockId);
        Integer value = counts.get(cacheKey);

        // a read is a use: without this the entry could look idle and be swept
        // by expireIdle() even while it is being read on every block placed
        if (value != null) {
            writtenAt.put(cacheKey, System.currentTimeMillis());
        }

        return value;
    }

    /**
     * @param owner   the protection owner, a name or a UUID
     * @param blockId the block id, or -1 for all protections
     * @param count   the count to remember
     */
    public synchronized void put(String owner, int blockId, int count) {
        String cacheKey = key(owner, blockId);

        expireIdle();
        counts.put(cacheKey, count);
        writtenAt.put(cacheKey, System.currentTimeMillis());
    }

    /**
     * Forget every cached count
     */
    public synchronized void clear() {
        counts.clear();
        writtenAt.clear();
    }

    /**
     * @return how many entries are cached
     */
    public synchronized int size() {
        return counts.size();
    }

    /**
     * Move the cached counts of one owner after one of their protections
     * appeared or disappeared.
     * <p/>
     * Only the entries that can be affected are touched: the "all blocks" entry
     * and the entry for the block id that changed. Adjusting every entry of the
     * owner (which is what the module used to do) drove the counts of the other
     * block types down as well, so a player could go past a per-block limit by
     * removing protections of a different kind.
     *
     * @param owner   the protection owner, a name or a UUID
     * @param blockId the block id of the protection that changed
     * @param delta   +1 when a protection was added, -1 when it was removed
     * @return TRUE if an entry was found and adjusted; FALSE means the caller
     *         knows nothing about this owner and should drop the whole cache
     */
    public synchronized boolean adjust(String owner, int blockId, int delta) {
        if (owner == null) {
            return false;
        }

        String key = cacheOwner(owner);
        String[] spellings = UUIDRegistry.storageKeys(owner);
        boolean matched = false;

        // iterate over a copy of the keys: only the values change, but it keeps
        // the intent obvious and safe for any future key rewrite
        Iterator<String> keys = new java.util.ArrayList<String>(counts.keySet()).iterator();

        while (keys.hasNext()) {
            String entryKey = keys.next();
            int separator = entryKey.lastIndexOf(':');

            if (separator < 0) {
                continue;
            }

            String entryOwner = entryKey.substring(0, separator);

            // the key form, or any other spelling this owner may have been
            // stored under (a legacy row holds the name, a current one a UUID)
            if (!entryOwner.equals(key) && !equalsAny(entryOwner, spellings)) {
                continue;
            }

            int entryBlock;

            try {
                entryBlock = Integer.parseInt(entryKey.substring(separator + 1));
            } catch (NumberFormatException e) {
                continue;
            }

            if (entryBlock != -1 && entryBlock != blockId) {
                continue;
            }

            int value = counts.get(entryKey) + delta;
            counts.put(entryKey, value < 0 ? 0 : value);
            writtenAt.put(entryKey, System.currentTimeMillis());
            matched = true;
        }

        return matched;
    }

    /**
     * Is this key owner one of the accepted spellings of the owner?
     */
    private static boolean equalsAny(String candidate, String[] spellings) {
        for (String spelling : spellings) {
            if (candidate.equals(cacheOwner(spelling))) {
                return true;
            }
        }

        return false;
    }

}
