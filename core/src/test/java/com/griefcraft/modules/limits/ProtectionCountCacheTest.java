package com.griefcraft.modules.limits;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The cached protection counts behind the limits module.
 * <p/>
 * The limit check knows the player name; the registration and removal hooks
 * know the protection owner, which after the UUID switch is a UUID. The cache
 * used to key on the name and adjust by the owner, so the two never met: a
 * count read once was never invalidated, and the player stayed "at the limit"
 * they had the first time. {@code adjust()} also decremented every block id of
 * that owner, not just the one that changed.
 */
public class ProtectionCountCacheTest {

    private static final String NAME = "Notch";
    private static final String UUID = "069a79f4-44e9-4726-a5be-fca90e38aaf5";

    @Test
    public void undashedUuidIsTheSameOwnerAsTheDashedOne() {
        // Minecraft prints the dashed form, some plugins store the plain one
        String undashed = UUID.replace("-", "");

        assertEquals(ProtectionCountCache.key(UUID, -1), ProtectionCountCache.key(undashed, -1));
        assertEquals(ProtectionCountCache.key(UUID, 54), ProtectionCountCache.key(undashed, 54));
    }

    @Test
    public void uuidIsNotConfusedWithAName() {
        // a name is not a UUID and must not be folded into one silently
        assertFalse(ProtectionCountCache.key(NAME, -1).equals(ProtectionCountCache.key(UUID, -1)));
    }

    @Test
    public void blockIdIsPartOfTheKey() {
        assertFalse(ProtectionCountCache.key(NAME, -1).equals(ProtectionCountCache.key(NAME, 54)));
    }

    @Test
    public void cachedCountIsReturned() {
        ProtectionCountCache cache = new ProtectionCountCache();

        assertNull(cache.get(NAME, -1));
        cache.put(NAME, -1, 7);
        assertEquals(7, cache.get(NAME, -1).intValue());
    }

    @Test
    public void legacyNameEntryIsStillFoundByTheHooks() {
        // a row written by an old build has the name as its owner; the hooks see
        // that name too, so the entry must be adjustable
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put(NAME, -1, 5);

        assertTrue(cache.adjust(NAME, 54, 1));
        assertEquals(6, cache.get(NAME, -1).intValue());
    }

    @Test
    public void addingAProtectionRaisesTheAllBlocksCount() {
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put(NAME, -1, 5);

        // a chest (id 54) was created by this player
        assertTrue(cache.adjust(NAME, 54, 1));
        assertEquals(6, cache.get(NAME, -1).intValue());
    }

    @Test
    public void removingAProtectionLowersIt() {
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put(NAME, -1, 5);

        assertTrue(cache.adjust(NAME, 54, -1));
        assertEquals(4, cache.get(NAME, -1).intValue());
    }

    @Test
    public void onlyTheChangedBlockIdMoves() {
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put(NAME, -1, 10);
        cache.put(NAME, 54, 6);  // chests
        cache.put(NAME, 61, 4);  // furnaces

        // a chest was removed
        assertTrue(cache.adjust(NAME, 54, -1));

        assertEquals(9, cache.get(NAME, -1).intValue());
        assertEquals(5, cache.get(NAME, 54).intValue());
        // the furnace count must not change: decrementing it let a player go
        // past the per-block limit by removing protections of another kind
        assertEquals(4, cache.get(NAME, 61).intValue());
    }

    @Test
    public void otherPlayersAreNotTouched() {
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put(NAME, -1, 5);
        cache.put("Herobrine", -1, 5);

        cache.adjust(NAME, 54, 1);

        assertEquals(6, cache.get(NAME, -1).intValue());
        assertEquals(5, cache.get("Herobrine", -1).intValue());
    }

    @Test
    public void countsNeverGoNegative() {
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put(NAME, -1, 0);

        cache.adjust(NAME, 54, -1);

        assertEquals(0, cache.get(NAME, -1).intValue());
    }

    @Test
    public void missingEntryIsReportedNotInvented() {
        ProtectionCountCache cache = new ProtectionCountCache();

        // nothing cached yet: the hook has nothing to adjust, and the next limit
        // check reads a count that already includes the new protection
        assertFalse(cache.adjust(NAME, 54, 1));
        assertNull(cache.get(NAME, -1));
    }

    @Test
    public void clearForgetsEverything() {
        ProtectionCountCache cache = new ProtectionCountCache();
        cache.put(NAME, -1, 5);
        cache.put(NAME, 54, 5);

        cache.clear();

        assertEquals(0, cache.size());
        assertNull(cache.get(NAME, -1));
    }

    @Test
    public void nullOwnerDoesNotBlowUp() {
        ProtectionCountCache cache = new ProtectionCountCache();

        assertFalse(cache.adjust(null, 54, 1));
        assertEquals(":54", ProtectionCountCache.key(null, 54));
    }
}
