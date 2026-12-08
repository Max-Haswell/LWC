package com.griefcraft.cache;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class MethodCounter {

    /**
     * A map of the counts.
     * <p/>
     * Concurrent on purpose. The counters are bumped from the cache, which is
     * touched from the main thread, from the flush thread and from async tasks
     * (backup restore, purge); a plain HashMap lost counts on concurrent
     * get()+put() - two increments read the same value and one was dropped -
     * and a report running at the same time as an increment could throw
     * ConcurrentModificationException out of {@link #sortByValue()} and take
     * {@code /lwc admin report} down with it.
     */
    private final ConcurrentMap<String, Integer> counts = new ConcurrentHashMap<String, Integer>();

    /**
     * Increment a method in the counts
     *
     * @param method
     */
    public void increment(String method) {
        // These are called from the hottest paths in the plugin - every
        // protection lookup, every hopper move - and the old code did
        // containsKey() + get() + put(), creating an Integer box on every call
        // (#667, #618, #734). A single get and put is enough.
        deltaMethod(method, 1);
    }

    /**
     * Decrement a method in the cache
     *
     * @param method
     */
    public void decrement(String method) {
        deltaMethod(method, -1);
    }

    /**
     * Get the counts for a method
     *
     * @param method
     * @return
     */
    public int get(String method) {
        if (method == null) {
            return 0;
        }

        Integer value = counts.get(method);
        return value == null ? 0 : value;
    }

    /**
     * Sorts the method counts by the value and returns an unmodifiable map for it
     *
     * @return
     */
    public Map<String, Integer> sortByValue() {
        // sort a copy, not the live map: the report walks the result while
        // other threads may still be counting
        return Collections.unmodifiableMap(sortByComparator(new LinkedHashMap<String, Integer>(counts), false));
    }

    /**
     * Handle increment / decrement
     *
     * @param method
     * @param delta
     */
    private void deltaMethod(String method, int delta) {
        if (method == null) {
            return;
        }

        // a single get() + put() is not atomic: two threads that read the same
        // current value both write current + delta and one of the two changes
        // disappears. The counter is a diagnostic, not data, but a
        // "/lwc admin report" that silently under-reports the hot paths is
        // worse than none. The synchronised block is short enough to stay off
        // the profile, and the map is a ConcurrentHashMap so reads from
        // get()/sortByValue() never see a half-written bucket.
        synchronized (counts) {
            Integer current = counts.get(method);
            counts.put(method, current == null ? delta : current + delta);
        }
    }

    /**
     * Sort a hashmap by the values
     * <p/>
     * credits: http://stackoverflow.com/questions/8119366/sorting-hashmap-by-values/13913206#13913206
     *
     * @param unsortMap
     * @param order
     * @return
     */
    private static Map<String, Integer> sortByComparator(Map<String, Integer> unsortMap, final boolean order) {
        List<Map.Entry<String, Integer>> list = new LinkedList<Map.Entry<String, Integer>>(unsortMap.entrySet());

        // Sorting the list based on values
        Collections.sort(list, new Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> o1,
                               Map.Entry<String, Integer> o2) {
                if (order) {
                    return o1.getValue().compareTo(o2.getValue());
                } else {
                    return o2.getValue().compareTo(o1.getValue());

                }
            }
        });

        // Maintaining insertion order with the help of LinkedList
        Map<String, Integer> sortedMap = new LinkedHashMap<String, Integer>();
        for (Map.Entry<String, Integer> entry : list) {
            sortedMap.put(entry.getKey(), entry.getValue());
        }

        return sortedMap;
    }

}
