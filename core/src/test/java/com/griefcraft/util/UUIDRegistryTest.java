package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Guards the two-state storage the UUID switch left behind: protection rows
 * written by old builds hold a player name, rows written by current builds hold
 * a UUID, and every lookup has to match both or it silently misses half of a
 * player's protections.
 */
public class UUIDRegistryTest {

    private static final String DASHED = "069a79f4-44e9-4726-a5be-fca90e38aaf5";
    private static final String UNDASHED = "069a79f444e94726a5befca90e38aaf5";

    @Test
    public void recognisesBothUuidSpellings() {
        assertTrue(UUIDRegistry.isValidUUID(DASHED));
        assertTrue(UUIDRegistry.isValidUUID(UNDASHED));
        assertTrue(UUIDRegistry.isValidUUID(DASHED.toUpperCase()));
    }

    @Test
    public void rejectsNamesAndNull() {
        assertFalse(UUIDRegistry.isValidUUID("Notch"));
        assertFalse(UUIDRegistry.isValidUUID(""));
        assertFalse(UUIDRegistry.isValidUUID("---------"));
        assertFalse(UUIDRegistry.isValidUUID(null));
    }

    @Test
    public void normalisesUndashedForm() {
        assertEquals(DASHED, UUIDRegistry.normalizeUUID(UNDASHED));
        assertEquals(DASHED, UUIDRegistry.normalizeUUID(DASHED));
        assertEquals("Notch", UUIDRegistry.normalizeUUID("Notch"));
        assertNull(UUIDRegistry.normalizeUUID(null));
    }

    @Test
    public void undashedKeyMatchesBothSpellings() {
        // a row may hold either form, so an undashed input has to look for both
        assertArrayEquals(new String[]{DASHED, UNDASHED}, UUIDRegistry.storageKeys(UNDASHED));
    }

    @Test
    public void dashedKeyIsAlreadyCanonical() {
        assertArrayEquals(new String[]{DASHED}, UUIDRegistry.storageKeys(DASHED));
    }

    @Test
    public void nullKeyDoesNotBlowUp() {
        assertArrayEquals(new String[]{""}, UUIDRegistry.storageKeys(null));
        assertNull(UUIDRegistry.toStorageKey(null));
    }
}
