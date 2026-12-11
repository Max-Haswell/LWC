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

package com.griefcraft.cache;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Similar to LRUCache but instead uses WeakReferences.
 * The key must be a hard ref, while the value will be a weak reference
 */
public class WeakLRUCache<K, V> implements Map<K, V> {

    /**
     * The backing linked hashmap for the cache
     */
    private final LinkedHashMap<K, WeakValue<V, K>> weakCache;

    /**
     * The queue of references to be removed
     */
    private final ReferenceQueue<? super V> queue = new ReferenceQueue();

    /**
     * The cache's max capacity
     * <p/>
     * Not final: {@code ProtectionCache.increaseIfNecessary()} raises the limit
     * of every cache it owns while the server is running, from the main thread,
     * and the eviction rule of the backing map reads it from whichever thread
     * is inserting. Without volatile the raised limit is not required to become
     * visible, so the adaptive growth could be ignored on other threads.
     */
    protected volatile int maxCapacity;

    /**
     * Amount of reads performed on the cache
     * <p/>
     * Atomic, like the counters of {@link LRUCache}: the cache is read from the
     * main thread and from async tasks (the admin cleanup walks every
     * protection), and a plain <code>reads++</code> from two threads loses
     * updates and publishes a half-written long on 32-bit JVMs.
     */
    private final AtomicLong reads = new AtomicLong();

    /**
     * Amount of writes performed on the cache
     */
    private final AtomicLong writes = new AtomicLong();

    public WeakLRUCache(int capacity) {
        this.maxCapacity = capacity;

        this.weakCache = new LinkedHashMap<K, WeakValue<V, K>>(maxCapacity) {
            @Override
            protected boolean removeEldestEntry(java.util.Map.Entry<K, WeakValue<V, K>> eldest) {
                return size() > maxCapacity;
            }
        };
    }

    /**
     * @return amount of reads on the cache
     */
    public long getReads() {
        return reads.get();
    }

    /**
     * @return amount of writes on the cache
     */
    public long getWrites() {
        return writes.get();
    }

    /**
     * Processes the reference queue and removes any garbage collected values
     */
    private void processQueue() {
        WeakValue<V, K> weakValue;
        while ((weakValue = (WeakValue<V, K>) queue.poll()) != null) {
            // remove the entry this reference came from, not whatever sits under
            // its key now: the value of a key can have been replaced between the
            // garbage collection and this poll (put() installs a new reference
            // for the same key), and removing by key alone threw that live value
            // away - the protection then disappeared from the cache and every
            // lookup for it went back to the database, or answered "no
            // protection" for a block that was still locked
            evictIfStale(weakValue.key, weakValue);
        }
    }

    /**
     * Drop a collected entry, unless its key has been given a new value since.
     * <p/>
     * Package visible so the rule can be checked without waiting for a garbage
     * collection.
     *
     * @param key       the key the collected value was stored under
     * @param reference the collected reference
     */
    void evictIfStale(Object key, Object reference) {
        // a conditional remove: Map.remove(key, value) is a Java 8 default
        // method, and LWC still runs on Java 7 servers (1.7.10)
        if (weakCache.get(key) == reference) {
            weakCache.remove(key);
        }
    }

    /**
     * Gets the size of the cache currently
     *
     * @return
     */
    public int size() {
        processQueue();
        return weakCache.size();
    }

    public boolean isEmpty() {
        processQueue();
        return weakCache.isEmpty();
    }

    public boolean containsKey(Object key) {
        processQueue();
        return weakCache.containsKey(key);
    }

    public boolean containsValue(Object value) {
        processQueue();
        return weakCache.containsValue(value);
    }

    public void clear() {
        processQueue();
        weakCache.clear();
    }

    public Set<K> keySet() {
        processQueue();
        return weakCache.keySet();
    }

    public V get(Object key) {
        reads.incrementAndGet();
        processQueue();

        WeakValue<V, K> weakRef = weakCache.get(key);
        V result = null;

        if (weakRef != null) {
            result = weakRef.get();

            // If the result is still null, we should remove it!
            if (result == null) {
                weakCache.remove(key);
            }
        }

        return result;
    }

    public V put(K key, V value) {
        writes.incrementAndGet();
        processQueue();

        WeakValue<V, K> oldRef = weakCache.put(key, new WeakValue<V, K>(value, key, queue));
        return oldRef != null ? oldRef.get() : null;
    }

    public V remove(Object key) {
        WeakValue<V, K> old = weakCache.remove(key);
        return old != null ? old.get() : null;
    }

    public void putAll(Map<? extends K, ? extends V> m) {
        throw new UnsupportedOperationException("putAll() is not supported by WeakLRUCache");
    }

    public Collection<V> values() {
        throw new UnsupportedOperationException("values() is not supported by WeakLRUCache");
    }

    public Set<Entry<K, V>> entrySet() {
        throw new UnsupportedOperationException("entrySet() is not supported by WeakLRUCache");
    }

    /**
     * A WeakValue which stores the value of the weak reference and the key in the HashMap
     * so it can be more quickly removed when GCd
     *
     * @param <V>
     * @param <K>
     */
    private final class WeakValue<V, K> extends WeakReference<V> {

        /**
         * The key for the value
         */
        private final K key;

        private WeakValue(V value, K key, ReferenceQueue<? super V> queue) {
            super(value, queue);
            this.key = key;
        }

    }

}
