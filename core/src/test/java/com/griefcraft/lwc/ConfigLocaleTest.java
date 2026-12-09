package com.griefcraft.lwc;

import com.griefcraft.util.config.ConfigLocale;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@code -Dhaswellcore.language} and the config templates.
 * <p/>
 * Two things are checked here: the Russian templates exist and have exactly the
 * keys of the English ones (a missing key would leave the admin with an
 * unexplained parameter, an extra one with a key LWC does not read), and setting
 * <code>core.locale</code> in a template keeps the file intact.
 * <p/>
 * The second one is the reason {@link ConfigLocale} exists at all: writing the
 * value through {@code Configuration.save()} dumps the parsed YAML back, i.e. it
 * deletes every explanation above every key - the whole point of the translated
 * template.
 */
public class ConfigLocaleTest {

    private static final String TEMPLATE = "# Основные настройки LWC.\n"
            + "# Комментарий, который должен остаться.\n"
            + "core:\n"
            + "\n"
            + "    # Язык сообщений LWC\n"
            + "    locale: en\n"
            + "    flushInterval: 10\n"
            + "\n"
            + "database:\n"
            + "    # locale: en в комментарии другого раздела\n"
            + "    adapter: sqlite\n";

    @Test
    public void theLocaleIsReplaced() {
        String updated = ConfigLocale.withLocale(TEMPLATE, "ru");

        assertTrue(updated, updated.contains("\n    locale: ru\n"));
        assertFalse("the English default is still in the file", updated.contains("locale: en\n    flushInterval"));
    }

    @Test
    public void theCommentsAreKept() {
        String updated = ConfigLocale.withLocale(TEMPLATE, "ru");

        assertTrue("the explanations above the keys were lost", updated.contains("# Комментарий, который должен остаться."));
        assertTrue(updated.contains("# Язык сообщений LWC"));
        assertTrue(updated.contains("flushInterval: 10"));
        assertTrue(updated.contains("adapter: sqlite"));
    }

    @Test
    public void onlyTheValueChanges() {
        String updated = ConfigLocale.withLocale(TEMPLATE, "ru");

        assertEquals(TEMPLATE.length() - "locale: en".length() + "locale: ru".length(), updated.length());
        assertEquals("the file is otherwise untouched",
                TEMPLATE.replace("    locale: en", "    locale: ru"), updated);
    }

    @Test
    public void crlfFilesStayCrlf() {
        String crlf = TEMPLATE.replace("\n", "\r\n");
        String updated = ConfigLocale.withLocale(crlf, "ru");

        assertTrue(updated.contains("    locale: ru\r\n"));
        assertFalse("a lone LF was mixed into a CRLF file", updated.contains("locale: ru\n"));
    }

    @Test
    public void aTemplateWithoutTheKeyIsReturnedAsItIs() {
        String other = "core:\n    flushInterval: 10\n";

        assertEquals(other, ConfigLocale.withLocale(other, "ru"));
        assertEquals(null, ConfigLocale.withLocale(null, "ru"));

        // "locale:" in another section is not the setting
        String elsewhere = "other:\n    locale: en\n";

        assertEquals(elsewhere, ConfigLocale.withLocale(elsewhere, "ru"));
    }

    @Test
    public void aCommentMentioningTheKeyIsNotTheKey() {
        String template = "core:\n    # здесь пишется locale: en\n    locale: en\n";
        String updated = ConfigLocale.withLocale(template, "ru");

        assertTrue("the comment line was replaced", updated.contains("# здесь пишется locale: en"));
        assertTrue(updated.endsWith("    locale: ru\n"));
    }

    @Test
    public void theRussianCoreTemplateHasTheSameKeysAsTheEnglishOne() throws IOException {
        String english = read("core.yml");
        String russian = read("ru" + File.separator + "core.yml");

        assertTrue("the Russian core.yml is missing", russian.length() > 0);

        assertTrue("core.locale is not set to Russian in the Russian template",
                russian.contains("    locale: ru"));

        // the keys, not the values: comments differ by design
        assertEquals("the set of keys differs between config/core.yml and config/ru/core.yml",
                keys(english), keys(russian));
    }

    @Test
    public void everyShippedConfigHasARussianTemplate() throws IOException {
        for (String name : new String[]{"core.yml", "limits.yml", "limitsv2.yml", "doors.yml",
                "magnet.yml", "worldguard.yml", "iconomy.yml"}) {
            String russian = read("ru" + File.separator + name);

            assertFalse("config/ru/" + name + " is missing", russian.isEmpty());
            assertEquals("the set of keys differs in config/ru/" + name, keys(read(name)), keys(russian));
            assertTrue("config/ru/" + name + " has an English explanation left: " + russian,
                    russian.contains("а") || russian.contains("е") || russian.contains("и"));
        }
    }

    /**
     * Every leaf key of a YAML file, in dot notation, sorted.
     * <p/>
     * Sections (a key with nothing after the colon) only contribute to the path
     * of their children, so the values and the comments may differ freely between
     * the two templates while the structure may not.
     *
     * @param yaml the file content
     * @return the keys, as one sorted string
     */
    private static String keys(String yaml) {
        List<String> keys = new ArrayList<String>();
        List<String> path = new ArrayList<String>();
        List<Integer> indents = new ArrayList<Integer>();

        for (String line : yaml.split("\n")) {
            String trimmed = line.trim();

            if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains(":")) {
                continue;
            }

            int indent = line.indexOf(trimmed.charAt(0));

            // a key at this indent closes every deeper section before it
            while (!indents.isEmpty() && indents.get(indents.size() - 1) >= indent) {
                indents.remove(indents.size() - 1);
                path.remove(path.size() - 1);
            }

            String key = trimmed.substring(0, trimmed.indexOf(':')).trim();
            StringBuilder full = new StringBuilder();

            for (String parent : path) {
                full.append(parent).append('.');
            }

            full.append(key);

            if (trimmed.indexOf(':') == trimmed.length() - 1) {
                // a section: remember it as the parent of the following lines
                path.add(key);
                indents.add(indent);
                continue;
            }

            keys.add(full.toString());
        }

        Collections.sort(keys);

        return keys.toString();
    }

    /**
     * @param name the path under config/, relative
     * @return the file content, or "" when it does not exist
     * @throws IOException when it cannot be read
     */
    private static String read(String name) throws IOException {
        File file = new File("src" + File.separator + "main" + File.separator + "resources"
                + File.separator + "config" + File.separator + name);

        if (!file.isFile()) {
            file = new File("core" + File.separator + "src" + File.separator + "main" + File.separator
                    + "resources" + File.separator + "config" + File.separator + name);
        }

        if (!file.isFile()) {
            throw new IOException("config/" + name + " was not found from " + new File("").getAbsolutePath());
        }

        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return out.toString("UTF-8");
        } finally {
            stream.close();
        }
    }
}
