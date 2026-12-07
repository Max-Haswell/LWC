package com.griefcraft.util.config;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * The read cache of a configuration node.
 * <p/>
 * Every value read through {@code getProperty()} is memoised, and the memo is
 * consulted before the real tree. Writing a value without dropping the memo
 * made the API half-apply itself: {@code optional.blacklistedBlocks} was saved
 * to core.yml correctly and the running server kept answering with the old
 * list, because reading that path had already cached the parent map.
 * <p/>
 * These tests work on the plain tree, no YAML file and no server are involved.
 */
public class ConfigurationCacheTest {

    /**
     * Builds the same shape the block listener reads: a list of block ids under
     * a nested node.
     */
    private static Map<String, Object> tree(List<String> blacklistedBlocks) {
        Map<String, Object> optional = new HashMap<String, Object>();
        optional.put("blacklistedBlocks", new ArrayList<String>(blacklistedBlocks));

        Map<String, Object> root = new HashMap<String, Object>();
        root.put("optional", optional);

        return root;
    }

    @Test
    public void readPathIsCached() {
        ConfigurationNode node = new ConfigurationNode(tree(new ArrayList<String>()));
        Object first = node.getProperty("optional.blacklistedBlocks");
        Object second = node.getProperty("optional.blacklistedBlocks");

        assertNotNull(first);
        // same instance: that is the cache doing its job
        assertEquals(System.identityHashCode(first), System.identityHashCode(second));
    }

    @Test
    public void writingAValueIsVisibleThroughTheParentPath() {
        ConfigurationNode node = new ConfigurationNode(tree(new ArrayList<String>()));

        // cache the path first - this is what the plugin does at startup
        assertNotNull(node.getProperty("optional.blacklistedBlocks"));

        List<String> updated = new ArrayList<String>();
        updated.add("154");
        node.setProperty("optional.blacklistedBlocks", updated);

        List<?> read = (List<?>) node.getProperty("optional.blacklistedBlocks");

        assertNotNull(read);
        // before setProperty() cleared the cache this still returned the empty
        // list that was cached before the write
        assertEquals(1, read.size());
        assertEquals("154", read.get(0));
    }

    @Test
    public void writingADeepKeyIsVisible() {
        ConfigurationNode node = new ConfigurationNode(tree(new ArrayList<String>()));

        node.setProperty("optional.groups.Builder.limit", 5);

        assertEquals("5", node.getString("optional.groups.Builder.limit"));
    }

    @Test
    public void removingAValueIsVisibleThroughTheParentPath() {
        ConfigurationNode node = new ConfigurationNode(tree(new ArrayList<String>()));

        assertNotNull(node.getProperty("optional.blacklistedBlocks"));
        node.removeProperty("optional.blacklistedBlocks");

        assertNull(node.getProperty("optional.blacklistedBlocks"));
    }

    @Test
    public void removingADeepKeyIsVisible() {
        ConfigurationNode node = new ConfigurationNode(tree(new ArrayList<String>()));
        node.setProperty("optional.marker", "x");

        assertEquals("x", node.getString("optional.marker"));
        node.removeProperty("optional.marker");

        assertNull(node.getString("optional.marker"));
    }

    @Test
    public void removingADeepKeyIsVisibleToItsParentKeys() {
        ConfigurationNode node = new ConfigurationNode(tree(new ArrayList<String>()));
        node.setProperty("optional.groups.Builder.limit", 5);
        node.setProperty("optional.groups.Default.limit", 2);

        // reading the parent caches its map
        List<String> keys = node.getKeys("optional.groups");
        assertNotNull(keys);
        assertEquals(2, keys.size());

        node.removeProperty("optional.groups.Builder");

        keys = node.getKeys("optional.groups");
        assertNotNull(keys);
        // before removeProperty() dropped the whole cache this still listed Builder
        assertEquals(1, keys.size());
        assertEquals("Default", keys.get(0));
    }

    @Test
    public void writingADeepKeyIsVisibleToItsParentKeys() {
        ConfigurationNode node = new ConfigurationNode(tree(new ArrayList<String>()));
        node.setProperty("optional.groups.Default.limit", 2);

        assertNotNull(node.getKeys("optional.groups"));

        node.setProperty("optional.groups.Builder.limit", 5);

        List<String> keys = node.getKeys("optional.groups");
        assertNotNull(keys);
        assertEquals(2, keys.size());
    }
}
