package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A start that failed silently is worse than a start that failed loudly.
 * <p/>
 * Two paths in {@code onEnable()} did exactly that:
 * <ul>
 * <li>{@code registerEvents()} sat inside {@code try { ... } catch
 * (NoSuchFieldError e) { }}. A server whose Bukkit is not the one this build was
 * compiled against (a missing {@code Material} or {@code EntityType} field)
 * threw, nothing was logged, and the whole set of registrations was skipped:
 * the plugin answered "loaded", the database was fine, and <b>no block listener
 * was attached</b> - every locked chest opened for anybody;</li>
 * <li>{@code loadLocales()} answered {@code return} when the plugin jar could
 * not be opened as a file (locked on Windows, replaced under a running server),
 * which left {@code messageParser} null. Every message then said "the locale
 * files could not be loaded", although the English bundle is inside that very
 * jar and the class loader already has it open.</li>
 * </ul>
 * This test is a source scan. It fails when either path goes back to swallowing
 * the problem, and it pins the shape that replaced them: every listener is
 * registered on its own, and the block listener in particular decides whether
 * LWC may stay enabled.
 */
public class ListenerRegistrationSourceTest {

    @Test
    public void theEnablePathDoesNotSwallowAListenerFailure() throws Exception {
        String source = read(byName("LWCPlugin.java"));
        String onEnable = methodBody(source, "public void onEnable()");

        assertTrue("onEnable() was not found - the scan proves nothing", onEnable != null);

        assertFalse("onEnable() still contains an empty catch around registerEvents(): a server whose "
                        + "listeners cannot be registered then looks like a healthy start. Keep the first "
                        + "failure and act on it:\n" + onEnable,
                onEnable.contains("catch (NoSuchFieldError e) {"));

        assertTrue("onEnable() no longer reacts to a failed listener registration",
                onEnable.contains("registrationFailure") && onEnable.contains("startup.listeners."));
    }

    @Test
    public void everyListenerIsRegisteredOnItsOwn() throws Exception {
        String source = read(byName("LWCPlugin.java"));
        String register = methodBody(source, "private void registerEvents()");

        assertTrue("registerEvents() was not found", register != null);

        int calls = occurrences(register, "registerListener(pluginManager,");

        assertTrue("registerEvents() does not register the four listeners separately through "
                        + "registerListener() - one failing registration then takes the others with it:\n" + register,
                calls == 4);

        assertTrue("the block listener has to be the one whose registration is remembered: it is what "
                        + "guards a locked block", register.contains("blockListenerRegistered = registerListener("));
    }

    @Test
    public void aMissingBlockListenerDisablesThePlugin() throws Exception {
        String source = read(byName("LWCPlugin.java"));
        String onEnable = methodBody(source, "public void onEnable()");

        assertTrue("onEnable() must disable LWC when the block listener could not be registered - without "
                        + "it every protection still exists and anyone can open it",
                onEnable.contains("!blockListenerRegistered") && onEnable.contains("disablePlugin(this)"));
    }

    @Test
    public void anUnreadableJarStillAnswersInEnglish() throws Exception {
        String source = read(byName("LWCPlugin.java"));
        String loadLocales = methodBody(source, "public void loadLocales()");

        assertTrue("loadLocales() was not found", loadLocales != null);

        assertTrue("the IOException branch no longer falls back to the bundle inside the jar: the server "
                        + "then runs without any messages at all, while the class loader can still read "
                        + "lang/lwc_en.properties:\n" + loadLocales,
                loadLocales.contains("loadDefaultFromClassLoader()"));

        assertTrue("the fallback has to actually build the parser",
                loadLocales.contains("messageParser = new SimpleMessageParser(locale);"));

        String fallback = methodBody(source, "private LWCResourceBundle loadDefaultFromClassLoader()");

        assertTrue("loadDefaultFromClassLoader() was not found", fallback != null);
        assertTrue("the fallback must read the English bundle through the class loader",
                fallback.contains("getResourceAsStream(\"/lang/lwc_en.properties\")"));
    }

    /**
     * Every console key the new log lines use has to be in both bundles: a
     * missing key answers the key itself, i.e. the admin sees
     * "startup.listeners.failed" in the log instead of what went wrong.
     */
    @Test
    public void theNewLogKeysExistInBothBundles() throws Exception {
        String english = read(byName("console_en.properties"));
        String russian = read(byName("console_ru.properties"));

        for (String key : new String[]{"startup.listeners.one-failed", "startup.listeners.failed",
                "startup.listeners.partial", "startup.locale.fallback-default"}) {
            assertTrue(key + " is missing from console_en.properties", english.contains("\n" + key + "="));
            assertTrue(key + " is missing from console_ru.properties", russian.contains("\n" + key + "="));
        }
    }

    private static int occurrences(String haystack, String needle) {
        int count = 0;
        int index = 0;

        while ((index = haystack.indexOf(needle, index)) >= 0) {
            count++;
            index += needle.length();
        }

        return count;
    }

    private static String methodBody(String source, String declaration) {
        int start = source.indexOf(declaration);

        if (start < 0) {
            return null;
        }

        int open = source.indexOf('{', start);

        if (open < 0) {
            return null;
        }

        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            // crude but enough for the methods under test: their string literals
            // carry no braces
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        return source.substring(open);
    }

    private static List<File> sources() {
        String separator = File.separator;
        List<File> files = new ArrayList<File>();

        for (String prefix : new String[]{"", ".." + separator, ".." + separator + ".." + separator}) {
            collect(new File(prefix + "core" + separator + "src" + separator + "main" + separator + "java"), files);
            collect(new File(prefix + "core" + separator + "src" + separator + "main" + separator + "resources" + separator + "lang"), files);
        }

        return files;
    }

    private static void collect(File dir, List<File> files) {
        File[] children = dir.listFiles();

        if (children == null) {
            return;
        }

        for (File child : children) {
            if (child.isDirectory()) {
                collect(child, files);
            } else {
                files.add(child);
            }
        }
    }

    private static File byName(String name) {
        for (File file : sources()) {
            if (file.getName().equals(name)) {
                return file;
            }
        }

        throw new IllegalStateException("the source scan missed " + name + " from "
                + new File("").getAbsolutePath() + " - the roots it reads are wrong, so the guard proves nothing");
    }

    private static String read(File file) throws Exception {
        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }
}
