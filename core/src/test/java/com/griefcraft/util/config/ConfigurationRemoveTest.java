package com.griefcraft.util.config;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Removing a dot-separated path that does not lead to a section.
 * <p/>
 * {@code removeProperty("a.b")} walked the tree and cast every intermediate
 * value to {@code Map}. When the value at that position was a list or a string
 * (for instance "optional.blacklistedBlocks.5", where
 * {@code optional.blacklistedBlocks} is a list), the cast threw
 * {@link ClassCastException} out of a plain config call - and the caller only
 * wanted to delete a key that is not there.
 * <p/>
 * The tests run against a plain tree; no YAML file and no server are involved.
 */
public class ConfigurationRemoveTest {

    /**
     * Builds a ConfigurationNode over the given root map.
     */
    private static ConfigurationNode node(Map<String, Object> root) {
        return new ConfigurationNode(root);
    }

    private static Map<String, Object> tree() {
        List<Object> blocks = new ArrayList<Object>();
        blocks.add("54");
        blocks.add("58");

        Map<String, Object> optional = new HashMap<String, Object>();
        optional.put("blacklistedBlocks", blocks);
        optional.put("useProtectionLimits", Boolean.TRUE);

        Map<String, Object> root = new HashMap<String, Object>();
        root.put("optional", optional);

        return root;
    }

    @Test
    public void removingThroughAListIsNotAnError() {
        Map<String, Object> root = tree();

        // used to throw ClassCastException: the intermediate value is a List
        node(root).removeProperty("optional.blacklistedBlocks.0");

        List<?> blocks = (List<?>) ((Map<?, ?>) root.get("optional")).get("blacklistedBlocks");
        assertEquals("an unremovable path must leave the list alone", 2, blocks.size());
    }

    @Test
    public void removingThroughAStringIsNotAnError() {
        Map<String, Object> root = tree();

        // used to throw ClassCastException: the intermediate value is a Boolean
        node(root).removeProperty("optional.useProtectionLimits.value");

        assertEquals(Boolean.TRUE, ((Map<?, ?>) root.get("optional")).get("useProtectionLimits"));
    }

    @Test
    public void removingAMissingSectionLeavesTheTreeIntact() {
        Map<String, Object> root = tree();

        node(root).removeProperty("database.adapter");

        assertNull("nothing was there to remove", root.get("database"));
    }

    @Test
    public void removingARealKeyStillWorks() {
        Map<String, Object> root = tree();

        node(root).removeProperty("optional.useProtectionLimits");

        assertNull(((Map<?, ?>) root.get("optional")).get("useProtectionLimits"));
        assertTrue(((Map<?, ?>) root.get("optional")).containsKey("blacklistedBlocks"));
    }
}
