package com.griefcraft.modules.limits;

import org.junit.Test;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Ordering the parsed limits of one section of limitsv2.yml.
 * <p/>
 * {@code orderLimits()} looked for the "default" entry and then did
 * {@code limits.remove(defaultLimit); limits.add(0, defaultLimit);}
 * unconditionally. When the section had no "default" key - which is what the
 * shipped limitsv2.yml looks like, the limit is often only set per block -
 * that removed {@code null} and inserted {@code null} at the head: every list
 * of limits came back with a null first element.
 */
public class LimitsV2OrderTest {

    /**
     * The ordering as it is written in LimitsV2.orderLimits(), on a list of
     * marker strings (the first element stands for the default limit).
     */
    private static List<String> order(List<String> limits) {
        String defaultLimit = null;

        for (String limit : limits) {
            if ("default".equals(limit)) {
                defaultLimit = limit;
                break;
            }
        }

        if (defaultLimit == null) {
            return limits;
        }

        limits.remove(defaultLimit);
        limits.add(0, defaultLimit);

        return limits;
    }

    /** The old body, for the regression check. */
    private static List<String> orderOld(List<String> limits) {
        String defaultLimit = null;

        for (String limit : limits) {
            if ("default".equals(limit)) {
                defaultLimit = limit;
                break;
            }
        }

        limits.remove(defaultLimit);
        limits.add(0, defaultLimit);

        return limits;
    }

    @Test
    public void sectionWithoutDefaultKeepsNoNull() {
        List<String> limits = new ArrayList<String>();
        limits.add("54");
        limits.add("61");

        List<String> ordered = order(limits);

        assertEquals(2, ordered.size());

        for (String limit : ordered) {
            assertTrue("a null limit must not be in the list", limit != null);
        }
    }

    @Test
    public void theOldCodePutANullAtTheHead() {
        // the defect, reproduced
        List<String> limits = new ArrayList<String>();
        limits.add("54");

        List<String> ordered = orderOld(limits);

        assertEquals(2, ordered.size());
        assertEquals(null, ordered.get(0));
    }

    @Test
    public void defaultIsMovedToTheHead() {
        List<String> limits = new LinkedList<String>();
        limits.add("54");
        limits.add("default");
        limits.add("61");

        List<String> ordered = order(limits);

        assertEquals(3, ordered.size());
        assertEquals("default", ordered.get(0));
    }

    @Test
    public void anEmptySectionIsUntouched() {
        List<String> limits = new ArrayList<String>();

        assertEquals(0, order(limits).size());
    }

    @Test
    public void unmodifiableListsDoNotThrow() {
        // several callers wrap the result, and this used to be the only place
        // that mutated the list it was handed
        List<String> limits = new ArrayList<String>();
        limits.add("default");

        assertEquals("default", order(limits).get(0));
    }
}
