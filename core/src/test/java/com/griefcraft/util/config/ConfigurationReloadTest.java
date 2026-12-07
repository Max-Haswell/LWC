package com.griefcraft.util.config;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * Reloading a configuration file.
 * <p/>
 * {@code /lwc admin reload} goes through {@link Configuration#load(File)}, so a
 * value read from the file must not survive the reload through the cache of
 * read values.
 * <p/>
 * The assertions are written against what the file says, not against the
 * absence of a value: after loading a document that does not mention a key,
 * that key must be gone - if it is still answered, it came from the cache and
 * not from the file.
 */
public class ConfigurationReloadTest {

    private static Configuration configurationWith(String key, String value) throws Exception {
        File dir = File.createTempFile("lwc-config", "");
        if (!dir.delete() || !dir.mkdirs()) {
            throw new IllegalStateException("could not create " + dir);
        }

        Configuration configuration = new Configuration(new File(dir, "core.yml"));
        configuration.root.clear();
        configuration.root.put(key, value);

        return configuration;
    }

    @Test
    public void reloadDropsValuesReadBeforeIt() throws Exception {
        Configuration configuration = configurationWith("groupPrefix", "old");

        // read it once, as the permission code does at startup
        assertEquals("old", configuration.getString("groupPrefix"));

        // /lwc admin reload, with the key removed from the file
        configuration.load(new ByteArrayInputStream("otherKey: new".getBytes("UTF-8")));

        assertNull(configuration.getString("groupPrefix"));
    }

    @Test
    public void reloadFromFileDropsValuesReadBeforeIt() throws Exception {
        Configuration configuration = configurationWith("groupPrefix", "old");
        assertEquals("old", configuration.getString("groupPrefix"));

        // the reloaded file no longer contains the key
        File file = File.createTempFile("lwc-core", ".yml");
        FileWriter writer = new FileWriter(file);
        try {
            writer.write("otherKey: new\n");
        } finally {
            writer.close();
        }
        configuration.load(file);

        assertNull(configuration.getString("groupPrefix"));
    }

    @Test
    public void failedLoadDoesNotLeaveStaleValuesCached() throws Exception {
        Configuration configuration = configurationWith("groupPrefix", "old");
        assertEquals("old", configuration.getString("groupPrefix"));

        // a file that cannot be opened: load(File) falls back to an empty root
        File missing = new File(new File(System.getProperty("java.io.tmpdir")), "lwc-does-not-exist-9f2a/core.yml");
        missing.getParentFile().mkdirs();
        missing.delete();
        configuration.load(missing);

        assertNull(configuration.getString("groupPrefix"));
    }

    @Test
    public void readingBeforeWritingDoesNotHideTheWrite() throws Exception {
        Configuration configuration = configurationWith("blocks", null);
        configuration.root.clear();

        List<String> empty = new ArrayList<String>();
        configuration.root.put("blocks", empty);

        // the listener reads the list at startup ...
        assertNotNull(configuration.getProperty("blocks"));

        // ... and a module replaces it at runtime
        List<String> updated = new ArrayList<String>();
        updated.add("54");
        configuration.setProperty("blocks", updated);

        List<?> read = (List<?>) configuration.getProperty("blocks");
        assertNotNull(read);
        assertEquals(1, read.size());
    }
}
