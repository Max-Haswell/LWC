package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertTrue;

/**
 * A plugin handle may only be cast after it was checked.
 * <p/>
 * {@code Bukkit.getPluginManager().getPlugin(name)} answers whatever the plugin
 * manager holds under that name - it is a plain lookup by name, and a shaded,
 * relocated or simply unrelated plugin can sit there. The old code cast the
 * result straight to the type it expected:
 * <pre>
 * Plugin plugin = ...getPlugin("Essentials");
 * essentials = (Essentials) plugin;      // ClassCastException
 * </pre>
 * Every one of these constructors runs from {@code LWC.load()}, so a single
 * mismatched (or renamed) entry made the cast throw out of the plugin's startup:
 * LWC disabled itself entirely instead of running without that optional
 * integration. {@code WorldGuard}, {@code Towny} and {@code BOSEconomy} were
 * already written as {@code instanceof ... else log/ignore}; the remaining three
 * were not.
 * <p/>
 * This test is a source scan: every {@code = (SomeType) plugin;} assignment has
 * to be preceded by an {@code instanceof SomeType} check in the same method.
 */
public class PluginCastSourceTest {

    /**
     * {@code = (com.foo.Bar) plugin;} - a cast of a plugin handle to a concrete
     * plugin class.
     */
    private static final Pattern CAST = Pattern.compile("=\\s*\\(\\s*([A-Za-z_][\\w.]*)\\s*\\)\\s*plugin\\s*;");

    @Test
    public void pluginHandlesAreCheckedWithInstanceofBeforeTheCast() throws Exception {
        List<String> offenders = new ArrayList<String>();

        for (File file : sources()) {
            String[] lines = read(file).split("\n");

            for (int i = 0; i < lines.length; i++) {
                Matcher matcher = CAST.matcher(lines[i]);

                if (!matcher.find()) {
                    continue;
                }

                String type = matcher.group(1);
                String simple = type.substring(type.lastIndexOf('.') + 1);

                if (!checkedAbove(lines, i, simple)) {
                    offenders.add(file.getName() + ":" + (i + 1) + " -> " + lines[i].trim());
                }
            }
        }

        assertTrue("these cast a plugin handle without an instanceof check: getPlugin(name) answers "
                        + "whatever the plugin manager holds under that name, and a shaded, relocated or "
                        + "unrelated plugin under it makes the cast throw a ClassCastException out of "
                        + "LWC.load() - i.e. the whole plugin disables itself instead of running without "
                        + "the optional integration. Check with instanceof and keep the handle null:\n"
                        + join(offenders),
                offenders.isEmpty());
    }

    /**
     * Is there an {@code instanceof <type>} check in the method the cast sits in?
     * <p/>
     * The check is looked for from the top of the enclosing method (or the start
     * of the file when no method header can be found), not just the few lines
     * above: a constructor may read the handle, test it and return early long
     * before the cast.
     */
    private static boolean checkedAbove(String[] lines, int castLine, String simple) {
        String needle = "instanceof " + simple;

        for (int i = castLine; i >= 0; i--) {
            if (lines[i].contains(needle)) {
                return true;
            }

            // a new method means the check belonged to something else
            if (i != castLine && lines[i].contains("public ") && lines[i].contains("(") && lines[i].contains(")")) {
                String trimmed = lines[i].trim();

                if (trimmed.startsWith("public ") && !trimmed.contains("=") && !trimmed.contains("return ")) {
                    return false;
                }
            }
        }

        return false;
    }

    /**
     * Every {@code .java} file under {@code core/src/main/java} and
     * {@code modules}. The tests run with the module's own folder as the working
     * directory as well as from the reactor root, so both are tried.
     */
    private static List<File> sources() {
        File root = null;

        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File candidate = new File(prefix + "core" + File.separator + "src" + File.separator + "main" + File.separator + "java");

            if (candidate.isDirectory()) {
                root = new File(prefix);
                break;
            }
        }

        if (root == null) {
            throw new IllegalStateException("core/src/main/java was not found from "
                    + new File("").getAbsolutePath() + " - the scan would prove nothing");
        }

        List<File> found = new ArrayList<File>();
        collect(new File(root, "core" + File.separator + "src" + File.separator + "main" + File.separator + "java"), found);
        collect(new File(root, "modules"), found);

        if (found.isEmpty()) {
            throw new IllegalStateException("no sources were found from " + root.getAbsolutePath()
                    + " - the scan would prove nothing");
        }

        return found;
    }

    private static void collect(File file, List<File> found) {
        if (file == null || !file.exists()) {
            return;
        }

        if (file.isFile()) {
            if (file.getName().endsWith(".java")) {
                found.add(file);
            }

            return;
        }

        File[] children = file.listFiles();

        if (children == null) {
            return;
        }

        for (File child : children) {
            if (child.isDirectory() && !child.getName().equals("target")) {
                collect(child, found);
            } else if (child.getName().endsWith(".java")) {
                found.add(child);
            }
        }
    }

    private static String join(List<String> lines) {
        StringBuilder builder = new StringBuilder();

        for (String line : lines) {
            builder.append("\n  ").append(line);
        }

        return builder.toString();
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
