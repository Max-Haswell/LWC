package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Two handles that used to be opened and forgotten.
 * <p/>
 * <ul>
 * <li>{@code LWCPlugin#loadLocales()} feeds the entries of the plugin jar to
 * {@code new PropertyResourceBundle(new InputStreamReader(openLocaleEntry(...)))}
 * and never closed the stream. The bundle copies its values in the constructor,
 * so nothing could close it later: every {@code /lwc admin reload} leaked one
 * open entry of the jar, and on Windows an open handle can stop the jar from
 * being replaced.</li>
 * <li>{@code Configuration.loaded} is read from other threads
 * ({@code ServerLanguage} looks core.yml up while a message is formatted,
 * including from the async cleanup/backup tasks), so it cannot be a plain
 * {@code HashMap} - a concurrent read during a resize answers null or loops.</li>
 * </ul>
 * This is a source scan: it fails if either shape comes back.
 */
public class LocaleStreamSourceTest {

    @Test
    public void localeStreamsAreClosedByTheReader() throws Exception {
        String source = read("core/src/main/java/com/griefcraft/lwc/LWCPlugin.java");

        assertFalse("loadLocales() hands the jar entry straight to InputStreamReader again, "
                        + "so nothing closes it",
                source.contains("new InputStreamReader(openLocaleEntry"));

        assertTrue("loadLocales() no longer goes through readLocaleBundle()",
                source.contains("readLocaleBundle(file,"));

        int start = source.indexOf("private static PropertyResourceBundle readLocaleBundle(");
        assertTrue("readLocaleBundle() is gone", start >= 0);

        String body = methodBody(source, start);
        assertNotNull(body);
        assertTrue("readLocaleBundle() no longer closes the stream:\n" + body,
                body.contains("stream.close()"));
        assertTrue("readLocaleBundle() lost its finally block:\n" + body,
                body.contains("finally"));
    }

    @Test
    public void theLoadedConfigMapIsConcurrent() throws Exception {
        String source = read("core/src/main/java/com/griefcraft/util/config/Configuration.java");

        assertTrue("Configuration.loaded is declared as a plain HashMap again",
                source.contains("ConcurrentHashMap<String, Configuration>()"));

        assertTrue("Configuration.loaded is not final any more",
                source.contains("private static final Map<String, Configuration> loaded"
                        + " = new java.util.concurrent.ConcurrentHashMap"));
    }

    /**
     * Extracts a method body from its declaration to its closing brace.
     */
    private static String methodBody(String source, int start) {
        int open = source.indexOf('{', start);

        if (open < 0) {
            return null;
        }

        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        return null;
    }

    /**
     * Reads a source file of the project, looking upwards for the module folder
     * so the test also runs from an IDE that starts in core/.
     */
    private static String read(String path) throws Exception {
        File file = null;

        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File candidate = new File(prefix + path);

            if (candidate.isFile()) {
                file = candidate;
                break;
            }
        }

        assertTrue("cannot find " + path + " from " + new File("").getAbsolutePath(), file != null);

        FileInputStream input = new FileInputStream(file);

        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;

            while ((read = input.read(buffer)) > 0) {
                output.write(buffer, 0, read);
            }

            return new String(output.toByteArray(), "UTF-8");
        } finally {
            input.close();
        }
    }
}
