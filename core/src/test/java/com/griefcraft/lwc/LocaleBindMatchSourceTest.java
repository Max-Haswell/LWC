package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertTrue;

/**
 * Every {@code sendLocale()} call has to bind the placeholders its message
 * actually uses.
 * <p/>
 * The bind names are plain strings on both sides - the code writes
 * {@code sendLocale(sender, "key", "name", value)} and the locale writes
 * {@code ... %name% ...} - so a typo in either one is invisible to the compiler
 * and the placeholder is printed to the player as literal text.
 * <p/>
 * That is exactly what happened to the economy line of {@code /lwc details}: the
 * message uses {@code %currencyname%}, the call in
 * {@code HistoryModule.sendDetails()} bound {@code "moneyname"}, and every entry
 * with a charge ended with a literal {@code %currencyname%} - in every language,
 * because all of them carry the same placeholder.
 * <p/>
 * This test reads the Java sources and the English locale and fails when a
 * message keeps a placeholder that its call does not bind. Colour markers
 * ({@code %red%} and friends) and the command aliases ({@code %cprivate%}, which
 * the parser expands from {@code cprivate.basic}) are not binds and are ignored.
 */
public class LocaleBindMatchSourceTest {

    /**
     * Markers that are not binds: the colour table of Colors and the command
     * aliases SimpleMessageParser substitutes on its own.
     */
    private static final Set<String> NOT_A_BIND = new LinkedHashSet<String>();

    static {
        for (String color : new String[]{"black", "navy", "green", "blue", "red", "purple", "gold",
                "lightgray", "gray", "darkpurple", "lightgreen", "lightblue", "rose", "lightpurple",
                "yellow", "white"}) {
            NOT_A_BIND.add(color);
        }

        for (String alias : new String[]{"cprivate", "cpublic", "cpassword", "cmodify", "cunlock",
                "cinfo", "cremove"}) {
            NOT_A_BIND.add(alias);
        }
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("%([a-zA-Z_][a-zA-Z0-9_]*)%");
    private static final Pattern SEND_LOCALE = Pattern.compile("sendLocale\\(");

    @Test
    public void everyBoundMessageBindsAllItsPlaceholders() throws Exception {
        Map<String, String> locale = locale();

        assertTrue("the English locale was not found - the scan proves nothing", locale.size() > 100);

        List<String> offenders = new ArrayList<String>();

        for (File file : sources()) {
            String source = read(file);
            Matcher call = SEND_LOCALE.matcher(source);

            while (call.find()) {
                // sendLocale(sender, key, name, value, ...) - the key is argument 2
                List<String> arguments = arguments(source, call.end() - 1);

                if (arguments.size() < 2) {
                    continue;
                }

                String key = literal(arguments.get(1));

                if (key == null || !locale.containsKey(key)) {
                    continue;
                }

                Set<String> bound = new LinkedHashSet<String>();

                for (int index = 2; index + 1 < arguments.size(); index += 2) {
                    String name = literal(arguments.get(index));

                    if (name != null) {
                        bound.add(name);
                    }
                }

                Set<String> missing = placeholders(locale.get(key));
                missing.removeAll(bound);

                if (!missing.isEmpty()) {
                    offenders.add(file.getName() + " -> " + key + " does not bind " + missing);
                }
            }
        }

        assertTrue("these sendLocale() calls leave a placeholder of their message unbound, so the "
                        + "player sees the literal %name% instead of the value. The bind name has to "
                        + "match the locale key exactly (or the locale has to stop using it):\n"
                        + join(offenders),
                offenders.isEmpty());
    }

    @Test
    public void theScannerActuallyFindsCalls() throws Exception {
        // a broken scanner would pass the test above by finding nothing at all
        int calls = 0;

        for (File file : sources()) {
            Matcher matcher = SEND_LOCALE.matcher(read(file));

            while (matcher.find()) {
                calls++;
            }
        }

        assertTrue("only " + calls + " sendLocale() calls were found; the scanner is broken", calls > 100);
    }

    /**
     * The placeholders of a message value, without the non-bind markers.
     */
    private static Set<String> placeholders(String value) {
        Set<String> placeholders = new LinkedHashSet<String>();
        Matcher matcher = PLACEHOLDER.matcher(value);

        while (matcher.find()) {
            if (!NOT_A_BIND.contains(matcher.group(1))) {
                placeholders.add(matcher.group(1));
            }
        }

        return placeholders;
    }

    /**
     * Splits the argument list of a call, starting at its opening parenthesis.
     */
    private static List<String> arguments(String source, int open) {
        List<String> arguments = new ArrayList<String>();

        int depth = 0;
        int start = open + 1;
        boolean quoted = false;

        for (int index = open; index < source.length(); index++) {
            char current = source.charAt(index);

            // a comma or a bracket inside a string literal is text, not syntax
            if (quoted) {
                if (current == '\\') {
                    index++;
                } else if (current == '"') {
                    quoted = false;
                }

                continue;
            }

            if (current == '"') {
                quoted = true;
            } else if (current == '(') {
                depth++;
            } else if (current == ')') {
                depth--;

                if (depth == 0) {
                    arguments.add(source.substring(start, index).trim());
                    return arguments;
                }
            } else if (current == ',' && depth == 1) {
                arguments.add(source.substring(start, index).trim());
                start = index + 1;
            }
        }

        return arguments;
    }

    /**
     * @return the content of a plain string literal, or null when the argument
     *         is not one (a concatenation, a variable, ...)
     */
    private static String literal(String argument) {
        if (argument.length() < 2 || argument.charAt(0) != '"' || argument.charAt(argument.length() - 1) != '"') {
            return null;
        }

        String content = argument.substring(1, argument.length() - 1);

        // a concatenation starts and ends with a quote but holds another one in
        // the middle: those keys are built at runtime and cannot be checked here
        return content.indexOf('"') >= 0 ? null : content;
    }

    /**
     * The English locale, read the way the tools/check-locales.py reader and the
     * resource bundle read it: a trailing backslash continues the value on the
     * next physical line and is dropped together with the newline.
     */
    private static Map<String, String> locale() throws Exception {
        Map<String, String> entries = new LinkedHashMap<String, String>();
        String pendingKey = null;
        StringBuilder pendingValue = null;

        for (String line : read(localeFile()).replace("\r\n", "\n").split("\n")) {
            if (pendingKey != null) {
                pendingValue.append(line);

                if (pendingValue.toString().endsWith("\\")) {
                    pendingValue.setLength(pendingValue.length() - 1);
                    continue;
                }

                entries.put(pendingKey, pendingValue.toString());
                pendingKey = null;
                continue;
            }

            String trimmed = line.trim();

            if (trimmed.isEmpty() || trimmed.startsWith("#") || line.indexOf('=') < 0) {
                continue;
            }

            String key = line.substring(0, line.indexOf('=')).trim();
            String value = line.substring(line.indexOf('=') + 1);

            if (value.endsWith("\\") && !value.endsWith("\\\\")) {
                pendingKey = key;
                pendingValue = new StringBuilder(value.substring(0, value.length() - 1));
                continue;
            }

            entries.put(key, value);
        }

        return entries;
    }

    /**
     * Every Java source of the plugin, core and modules.
     */
    private static List<File> sources() {
        List<File> sources = new ArrayList<File>();

        collect(new File(root(), "core" + File.separator + "src" + File.separator + "main"
                + File.separator + "java"), sources);

        File[] moduleDirectories = new File(root(), "modules").listFiles();

        if (moduleDirectories != null) {
            for (File directory : moduleDirectories) {
                collect(new File(directory, "src" + File.separator + "main" + File.separator + "java"), sources);
            }
        }

        assertTrue("no Java sources were found from " + new File("").getAbsolutePath()
                + " - the scan would prove nothing", !sources.isEmpty());

        return sources;
    }

    private static void collect(File directory, List<File> sources) {
        File[] files = directory.listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.isDirectory()) {
                collect(file, sources);
            } else if (file.getName().endsWith(".java")) {
                sources.add(file);
            }
        }
    }

    private static File localeFile() {
        return new File(root(), "core" + File.separator + "src" + File.separator + "main" + File.separator
                + "resources" + File.separator + "lang" + File.separator + "lwc_en.properties");
    }

    /**
     * The repository root, wherever the test is started from.
     */
    private static File root() {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            if (new File(prefix, "core" + File.separator + "src").isDirectory()) {
                return new File(prefix);
            }
        }

        return new File(".");
    }

    private static String join(List<String> offenders) {
        StringBuilder builder = new StringBuilder();

        for (String offender : offenders) {
            builder.append("  ").append(offender).append('\n');
        }

        return builder.toString();
    }

    private static String read(File file) throws Exception {
        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;

            while ((read = stream.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }
}
