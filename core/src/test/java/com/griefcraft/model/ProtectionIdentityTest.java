package com.griefcraft.model;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The identity of a protection.
 * <p/>
 * The protection cache is a {@code LinkedHashMap<Protection, Object>} and the
 * history cache is a {@code HashSet}, so {@code equals()} and
 * {@code hashCode()} decide whether one protection occupies one slot.
 * <ul>
 * <li>{@code equals()} required {@code owner != null}, so a protection without
 * an owner was not even equal to <b>itself</b>.</li>
 * <li>{@code hashCode()} mixed in {@code creation}, which {@code equals()} never
 * looks at: two objects that {@code equals()} declares equal could land in
 * different buckets, and the map then kept both.</li>
 * </ul>
 * The objects are built by hand; no database and no server are involved.
 */
public class ProtectionIdentityTest {

    private static Protection protection(int id, String owner, String world) {
        Protection protection = new Protection();
        protection.setId(id);
        protection.setOwner(owner);
        protection.setWorld(world);
        protection.setX(1);
        protection.setY(64);
        protection.setZ(1);

        return protection;
    }

    @Test
    public void aProtectionWithoutAnOwnerIsEqualToItself() {
        // the entity protections of older builds have no owner column value
        Protection protection = protection(1, null, "world");

        assertTrue("equals() answered false for the same object", protection.equals(protection));
    }

    @Test
    public void twoRowsWithoutAnOwnerStillDifferById() {
        Protection first = protection(1, null, "world");
        Protection second = protection(2, null, "world");

        assertFalse(first.equals(second));
        assertTrue(protection(1, null, "world").equals(protection(1, null, "world")));
    }

    @Test
    public void theCreationDateDoesNotChangeTheHash() {
        Protection first = protection(7, "owner", "world");
        Protection second = protection(7, "owner", "world");

        first.setCreation("2015-01-01 00:00:00.0");
        second.setCreation("2020-12-31 23:59:59.0");

        // the two are equal by equals(), so they must be equal by hashCode()
        assertEquals(first, second);
        assertEquals("equal objects must have the same hash", first.hashCode(), second.hashCode());
    }

    @Test
    public void theCacheKeepsOneEntryPerRow() {
        Protection first = protection(9, "owner", "world");
        Protection second = protection(9, "owner", "world");

        first.setCreation("2015-01-01 00:00:00.0");
        second.setCreation("2020-12-31 23:59:59.0");

        Map<Protection, Object> cache = new HashMap<Protection, Object>();
        cache.put(first, null);
        cache.put(second, null);

        assertEquals("one row has to occupy one slot", 1, cache.size());
    }

    @Test
    public void aProtectionWithoutAnOwnerIsOneEntryInASet() {
        Protection protection = protection(3, null, "world");
        Set<Protection> set = new HashSet<Protection>();

        set.add(protection);

        assertTrue(set.contains(protection));
        assertEquals(1, set.size());
    }
}
