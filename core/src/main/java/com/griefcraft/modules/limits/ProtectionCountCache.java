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
     */
    private final Map<String, Integer> counts = new HashMap<String, Integer>();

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

        return normalized.toLowerCase();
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
    public Integer get(String owner, int blockId) {
        return counts.get(key(owner, blockId));
    }

    /**
     * @param owner   the protection owner, a name or a UUID
     * @param blockId the block id, or -1 for all protections
     * @param count   the count to remember
     */
    public void put(String owner, int blockId, int count) {
        counts.put(key(owner, blockId), count);
    }

    /**
     * Forget every cached count
     */
    public void clear() {
        counts.clear();
    }

    /**
     * @return how many entries are cached
     */
    public int size() {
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
    public boolean adjust(String owner, int blockId, int delta) {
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
