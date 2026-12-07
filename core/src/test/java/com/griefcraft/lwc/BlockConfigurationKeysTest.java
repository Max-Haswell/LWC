package com.griefcraft.lwc;

import org.bukkit.Material;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Guards the configuration keys used to decide whether a block is protectable.
 * <p/>
 * A block added by a mod has no {@link Material} at all - CraftBlock#getType()
 * is Material.getMaterial(id), which is null above the vanilla range - so the
 * numeric id is the only key such a block can match. Leaving it out (or
 * dereferencing the null material) is what made modded servers throw
 * "An internal error occurred" and made protecting modded blocks impossible
 * (#676, #748, #762, #847).
 */
public class BlockConfigurationKeysTest {

    @Test
    public void moddedBlockIsAddressableByItsId() {
        List<String> keys = LWC.configurationNames(null, 6306, 0);

        assertTrue("numeric id must be offered for a block without a Material",
                keys.contains("6306"));
        assertTrue("id:data must be offered as well", keys.contains("6306:0"));
        assertTrue("wildcard must be the last fallback", keys.contains("*"));
    }

    @Test
    public void moddedBlockOnlyHasNumericKeys() {
        List<String> keys = LWC.configurationNames(null, 4091, 3);

        // nothing name-based can be generated, and nothing may be null either
        for (String key : keys) {
            assertFalse("null key generated for a modded block", key == null || key.isEmpty());
        }

        assertEquals(4, keys.size());
    }

    @Test
    public void wildcardsComeLastSoSpecificEntriesWin() {
        List<String> keys = LWC.configurationNames(null, 6306, 2);

        assertEquals("*", keys.get(keys.size() - 2));
        assertEquals("6306:*", keys.get(keys.size() - 1));
    }

    @Test
    public void vanillaBlockStillHasItsNameFirst() {
        List<String> keys = LWC.configurationNames(Material.CHEST, Material.CHEST.getId(), 0);

        assertEquals("chest", keys.get(0));
        assertTrue(keys.contains("chest:0"));
        assertTrue(keys.contains(String.valueOf(Material.CHEST.getId())));
    }

    @Test
    public void dataOmittedWhenNotAsked() {
        List<String> keys = LWC.configurationNames(Material.HOPPER, Material.HOPPER.getId(), -1);

        assertFalse("no id:data key expected", keys.contains(Material.HOPPER.getId() + ":-1"));
        assertTrue(keys.contains("hopper"));
    }
}
