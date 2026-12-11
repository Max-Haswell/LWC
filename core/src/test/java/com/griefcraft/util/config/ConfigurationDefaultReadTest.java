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
 * Reading a setting with a fallback may not change the configuration.
 * <p/>
 * {@code getString/getInt/getDouble/getBoolean(path, def)} used to call
 * {@code setProperty(path, def)} when the key was absent. That mutation went into
 * the tree {@code save()} writes back, so a plain read added the key to the file,
 * and it cleared the value cache on every miss. Reads come from threads other
 * than the one that owns the config as well (the console language lookup, async
 * backup tasks), so a read that writes is also a race.
 * <p/>
 * The defaults in the call sites exist to survive a missing or older key - not
 * to repair the file; {@code ConfigUpdater} is what adds keys to a config, and
 * it saves only when it really added or removed something.
 */
public class ConfigurationDefaultReadTest {

    private static Map<String, Object> tree() {
        Map<String, Object> optional = new HashMap<String, Object>();
        optional.put("exemptBlocks", new ArrayList<String>());

        Map<String, Object> root = new HashMap<String, Object>();
        root.put("optional", optional);

        return root;
    }

    @Test
    public void readDefaultsAreReturnedButNotStored() {
        ConfigurationNode node = new ConfigurationNode(tree());

        assertEquals("true", node.getString("optional.requireLogin", "true"));
        assertEquals(5, node.getInt("core.flushInterval", 5));
        assertEquals(1.5D, node.getDouble("core.multiplier", 1.5D), 0.0D);
        assertTrue(node.getBoolean("optional.allowOptOut", true));

        // the read is a read: nothing was created under the parent node
        assertNull("a defaulted read wrote the key into the config",
                node.getProperty("optional.requireLogin"));
        assertNull(node.getProperty("core.flushInterval"));
        assertNull(node.getProperty("core.multiplier"));
        assertNull(node.getProperty("optional.allowOptOut"));

        // and it did not invent the parent sections either
        assertNull(node.getProperty("core"));

        List<String> keys = node.getKeys("optional");
        assertEquals(1, keys.size());
        assertEquals("exemptBlocks", keys.get(0));
    }

    @Test
    public void anExplicitWriteStillWins() {
        ConfigurationNode node = new ConfigurationNode(tree());

        node.setProperty("optional.autoRegister", "private");

        assertEquals("private", node.getString("optional.autoRegister", "off"));
    }
}
