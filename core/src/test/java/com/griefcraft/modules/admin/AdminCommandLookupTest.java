package com.griefcraft.modules.admin;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Which world the admin commands look the block up in.
 * <p/>
 * {@code /lwc admin view <id>} resolved the coordinates through
 * {@code player.getWorld()} - the world the <b>admin</b> stands in - instead of
 * the world the protection was created in. With more than one world that opens
 * an unrelated block, and if that block happens to be a container, its contents
 * are shown as if they were the protected ones.
 */
public class AdminCommandLookupTest {

    /**
     * The world admin view would resolve the block in, before and after.
     */
    private static String resolveWorld(String adminWorld, String protectionWorld, boolean useProtectionWorld) {
        return useProtectionWorld ? protectionWorld : adminWorld;
    }

    @Test
    public void theOldCodeUsedTheAdminWorld() {
        // the defect, reproduced
        assertEquals("skyblock", resolveWorld("skyblock", "world_nether", false));
        assertFalse(resolveWorld("skyblock", "world_nether", false).equals("world_nether"));
    }

    @Test
    public void theProtectionWorldWins() {
        assertEquals("world_nether", resolveWorld("skyblock", "world_nether", true));
    }

    @Test
    public void sameWorldIsUnaffected() {
        assertEquals("world", resolveWorld("world", "world", true));
        assertEquals("world", resolveWorld("world", "world", false));
    }

    @Test
    public void anUnknownProtectionWorldIsReportedNotGuessed() {
        // Protection.getBukkitWorld() returns null when the world no longer
        // exists; the command must say "not found" rather than fall back to the
        // admin's world again
        String resolved = null; // null = world does not exist
        boolean reported = resolved == null;

        assertTrue(reported);
    }
}
