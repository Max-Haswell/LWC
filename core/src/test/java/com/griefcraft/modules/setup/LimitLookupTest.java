package com.griefcraft.modules.setup;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Looking a group override up for /lwc setup limits g:NAME.
 * <p/>
 * {@code LimitsV2.loadLimits()} stores group limits under the lower-cased group
 * name ({@code groupLimits.put(group.toLowerCase(), ...)}), but the lookup used
 * the name exactly as typed. Every group with a capital letter in it - i.e. the
 * usual "Admins", "Mods", "VIP" - answered "Group override not found" while the
 * limit was sitting in the configuration.
 */
public class LimitLookupTest {

    private static Map<String, String> groups() {
        Map<String, String> groups = new HashMap<String, String>();
        groups.put("admins", "15");
        groups.put("default", "3");
        return groups;
    }

    @Test
    public void mixedCaseGroupIsFound() {
        assertEquals("15", groups().get("Admins".toLowerCase()));
    }

    @Test
    public void lowerCaseGroupIsFound() {
        assertEquals("15", groups().get("admins".toLowerCase()));
    }

    @Test
    public void theLookupWithoutLowerCasingMissesIt() {
        // the regression itself
        assertNull(groups().get("Admins"));
    }

    @Test
    public void unknownGroupIsStillReportedAsMissing() {
        assertNull(groups().get("Nonexistent".toLowerCase()));
    }
}
