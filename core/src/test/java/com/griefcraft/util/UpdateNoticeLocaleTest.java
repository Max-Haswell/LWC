package com.griefcraft.util;

import com.griefcraft.lwc.MessageParser;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The update notice in the console follows {@code core.locale}.
 * <p/>
 * {@code Updater.checkForUpdate()} printed a hardcoded English sentence, so a
 * server set to Russian ({@code core.locale: ru}) announced a new release in
 * English - the one line in the log that ignored the configured language. Every
 * other LWC message goes through the message parser, which resolves
 * {@code core.locale} and falls back to the built-in English bundle; the notice
 * now does the same.
 */
public class UpdateNoticeLocaleTest {

    @Test
    public void theNoticeIsTranslated() {
        MessageParser parser = parser(
                "protection.update.available", "Доступна новая версия LWC: v%latest% (у вас v%current%).",
                "protection.update.download", "Скачать: %url%");

        assertEquals("Доступна новая версия LWC: v4.6.0 (у вас v4.5.65).",
                Updater.renderUpdateNotice(parser, "protection.update.available",
                        "A new LWC release is available: v%latest% (you are running v%current%).",
                        "latest", "4.6.0", "current", "4.5.65"));
    }

    @Test
    public void theDownloadLineIsTranslated() {
        MessageParser parser = parser("protection.update.download", "Скачать: %url%");

        assertEquals("Скачать: https://github.com/Max-Haswell/LWC/releases",
                Updater.renderUpdateNotice(parser, "protection.update.download", "Download it here: %url%",
                        "url", Updater.RELEASES_URL));
    }

    @Test
    public void aMissingKeyFallsBackToEnglish() {
        MessageParser parser = parser();

        assertEquals("A new LWC release is available: v4.6.0 (you are running v4.5.65).",
                Updater.renderUpdateNotice(parser, "protection.update.available",
                        "A new LWC release is available: v%latest% (you are running v%current%).",
                        "latest", "4.6.0", "current", "4.5.65"));
    }

    @Test
    public void aMissingParserStillPrintsTheNotice() {
        // the update check runs on an async task; a locale that could not be
        // loaded (or a reload in progress) must not silence the notice
        assertEquals("A new LWC release is available: v4.6.0 (you are running v4.5.65).",
                Updater.renderUpdateNotice(null, "protection.update.available",
                        "A new LWC release is available: v%latest% (you are running v%current%).",
                        "latest", "4.6.0", "current", "4.5.65"));
    }

    @Test
    public void colorsAreStrippedAndLinesJoined() {
        // a translated value is allowed to carry the usual %color% markers and
        // to be written across several properties lines; the console has no
        // colors and must stay one line per fact
        MessageParser parser = parser("protection.update.available",
                "\n%green%Доступна новая версия LWC:%white% v%latest% \n(у вас v%current%).");

        String notice = Updater.renderUpdateNotice(parser, "protection.update.available",
                "A new LWC release is available: v%latest% (you are running v%current%).",
                "latest", "4.6.0", "current", "4.5.65");

        assertEquals("Доступна новая версия LWC: v4.6.0 (у вас v4.5.65).", notice);
        assertFalse("a section sign reached the console: " + notice, notice.contains("\u00A7"));
        assertFalse(notice.contains("\n"));
    }

    @Test
    public void theConsoleCallGoesThroughTheLocalizedRenderer() {
        // the renderer above is only useful if checkForUpdate() actually calls
        // it: the notice used to be a literal English sentence passed to
        // lwc.log(), which ignored core.locale entirely
        String source = read("Updater.java");

        assertFalse("checkForUpdate() logs a hardcoded English sentence again - "
                        + "core.locale: ru would print this one line in English",
                source.contains("lwc.log(\"A new LWC release is available")
                        || source.contains("lwc.log(\"Download it here: \""));

        assertTrue(source, source.contains("renderUpdateNotice(lwc.getPlugin().getMessageParser()"));
    }

    @Test
    public void theNoticeIsLoggedAsAWarning() {
        // An update notice is not progress output: it is the one line that says
        // the server runs a stale build. Logged at INFO it looked exactly like
        // "Flushing protection updates (3)" and was the first line a level
        // filter dropped, so the console showed "[INFO]:" for it.
        String source = read("Updater.java");

        assertFalse("checkForUpdate() logs the notice at INFO again - it is a warning, not progress output",
                source.contains("lwc.log(renderUpdateNotice("));
        assertTrue(source, source.contains("lwc.warn(notice)"));

        // one warning, not two: the pair used to be printed on two lines, so the
        // download link sat on a line of its own in a busy log
        assertEquals("checkForUpdate() warns twice again - the notice and the link "
                + "belong in one line", 1, count(source, "lwc.warn("));

        assertTrue(source, source.contains("\"protection.update.download\""));
    }

    @Test
    public void theEnglishKeyExists() {
        // guards the locale files themselves: without the key every language
        // silently printed the fallback, i.e. English
        assertTrue(read("lwc_en.properties").contains("protection.update.available="));
        assertTrue(read("lwc_en.properties").contains("protection.update.download="));
    }

    @Test
    public void theRussianKeyIsTranslated() {
        String ru = read("lwc_ru.properties");

        assertTrue("the Russian locale has no update notice: the console stays English",
                ru.contains("protection.update.available="));
        assertTrue(ru, ru.contains("Доступна новая версия LWC"));
        assertTrue(ru, ru.contains("protection.update.download="));
    }

    /**
     * A parser that knows exactly the given key/value pairs.
     */
    private static MessageParser parser(String... keysAndValues) {
        final Map<String, String> messages = new HashMap<String, String>();

        for (int index = 0; index + 1 < keysAndValues.length; index += 2) {
            String value = keysAndValues[index + 1];

            for (Map.Entry<String, String> color : Colors.localeColors.entrySet()) {
                value = StringUtil.fastReplace(value, color.getKey(), color.getValue());
            }

            messages.put(keysAndValues[index], value);
        }

        return new MessageParser() {
            public String parseMessage(String key, Object... args) {
                String message = messages.get(key);

                if (message == null) {
                    return null;
                }

                for (int index = 0; index + 1 < args.length; index += 2) {
                    message = StringUtil.fastReplace(message, "%" + args[index] + "%",
                            args[index + 1] == null ? "" : args[index + 1].toString());
                }

                return message;
            }
        };
    }

    private static int count(String haystack, String needle) {
        int found = 0;
        int index = 0;

        while ((index = haystack.indexOf(needle, index)) >= 0) {
            found++;
            index += needle.length();
        }

        return found;
    }

    private static String read(String name) {
        String[] prefixes = {"", ".." + java.io.File.separator,
                ".." + java.io.File.separator + ".." + java.io.File.separator};

        for (String prefix : prefixes) {
            java.io.File file = name.endsWith(".java")
                    ? new java.io.File(prefix + "core" + java.io.File.separator + "src"
                        + java.io.File.separator + "main" + java.io.File.separator + "java"
                        + java.io.File.separator + "com" + java.io.File.separator + "griefcraft"
                        + java.io.File.separator + "util" + java.io.File.separator + name)
                    : new java.io.File(prefix + "core" + java.io.File.separator + "src"
                        + java.io.File.separator + "main" + java.io.File.separator + "resources"
                        + java.io.File.separator + "lang" + java.io.File.separator + name);

            if (file.isFile()) {
                try {
                    java.io.InputStream in = new java.io.FileInputStream(file);

                    try {
                        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                        byte[] buffer = new byte[8192];
                        int length;

                        while ((length = in.read(buffer)) > 0) {
                            out.write(buffer, 0, length);
                        }

                        return new String(out.toByteArray(), "UTF-8");
                    } finally {
                        in.close();
                    }
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        }

        throw new IllegalStateException(name + " was not found");
    }
}
