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

import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicLong;

public class LRUCache<K, V> extends LinkedHashMap<K, V> {

    /**
     * The max number of entries allowed
     * <p/>
     * Changed at runtime by {@code ProtectionCache.increaseIfNecessary()} (the
     * adaptive growth of the protection cache), so it cannot be final; volatile
     * so the new limit is seen by whichever thread inserts next.
     */
    protected volatile int maxCapacity;

    /**
     * Amount of reads performed on the cache
     * <p/>
     * Atomic: the cache is read from the main thread and from async tasks (the
     * admin cleanup walks every protection), and a plain <code>reads++</code>
     * loses updates when two threads do it at once - and publishes a half
     * written long on a 32-bit JVM.
     */
    private final AtomicLong reads = new AtomicLong();

    /**
     * Amount of writes performed on the cache
     */
    private final AtomicLong writes = new AtomicLong();

    public LRUCache(int maxCapacity) {
        super(maxCapacity, 0.75f, true);
        this.maxCapacity = maxCapacity;
    }

    @Override
    public V get(Object key) {
        reads.incrementAndGet();
        return super.get(key);
    }

    @Override
    public V put(K key, V value) {
        writes.incrementAndGet();
        return super.put(key, value);
    }

    @Override
    protected boolean removeEldestEntry(java.util.Map.Entry<K, V> eldest) {
        return size() > maxCapacity;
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

}
