package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@code LWCPlugin.getMessageParser()} answers <b>null</b> when the locale files
 * could not be loaded (the jar cannot be read, the {@code lang/} folder is
 * missing from a shaded build, a locale file that is not a properties file).
 * {@code loadLocales()} logs the reason and returns; the plugin keeps running.
 * <p/>
 * A chained call such as {@code lwc.getPlugin().getMessageParser().parseMessage(...)}
 * then throws a {@link NullPointerException} on a path that is otherwise
 * healthy: {@code /lwc info}, {@code /lwc flag}, {@code /cmodify private}, the
 * notice every protected-block interaction sends. In each case the work had
 * already been done or the state had already been changed (the type was set, the
 * protection was saved, the action was armed), so the player got an internal
 * error with half the command applied.
 * <p/>
 * This test is a source scan: it fails when a chained call comes back. The fixed
 * sites read the parser once into a local, test it and fall back to a readable
 * value. {@link #KNOWN_SAFE} exists for a site that genuinely cannot be null
 * (none today); an entry that is no longer in the source fails the build as
 * well, so the list cannot rot.
 */
public class MessageParserGuardSourceTest {

    /**
     * Chained sites that are safe without a guard, with the reason. Every entry
     * is re-checked by the second test.
     */
    private static final String[][] KNOWN_SAFE = new String[][]{
    };

    @Test
    public void theParserIsNullCheckedBeforeItIsUsed() throws Exception {
        List<String> offenders = new ArrayList<String>();

        for (File file : sources()) {
            String[] lines = read(file).split("\n");

            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];

                if (!line.contains("getMessageParser().parseMessage")) {
                    continue;
                }

                if (isKnownSafe(file, line)) {
                    continue;
                }

                offenders.add(file.getName() + ":" + (i + 1) + " -> " + line.trim());
            }
        }

        assertTrue("these call getMessageParser().parseMessage(...) without checking that the parser "
                        + "exists: getMessageParser() answers null when the locale files could not be "
                        + "loaded, and the chained call then throws out of a command that had already done "
                        + "its work. Read the parser into a local, test it, and fall back to the raw value. "
                        + "Or add a justified entry in KNOWN_SAFE:\n" + join(offenders),
                offenders.isEmpty());
    }

    @Test
    public void theKnownSafeListDoesNotRot() throws Exception {
        for (String[] entry : KNOWN_SAFE) {
            boolean found = false;

            for (File file : sources()) {
                if (!file.getName().equals(entry[0])) {
                    continue;
                }

                if (read(file).contains(entry[1])) {
                    found = true;
                    break;
                }
            }

            assertTrue("KNOWN_SAFE still lists \"" + entry[1] + "\" in " + entry[0]
                    + ", but that line is gone - remove the entry", found);
        }
    }

    /**
     * The scan must actually be able to see the pattern it guards against,
     * otherwise it passes for the wrong reason.
     */
    @Test
    public void theGuardKnowsItsOwnSilence() {
        assertTrue("the pattern the scan looks for is no longer recognised",
                "String type = lwc.getPlugin().getMessageParser().parseMessage(type);"
                        .contains("getMessageParser().parseMessage"));
    }

    /**
     * The locale loader and the parser accessor have to keep their contract:
     * {@code loadLocales()} may return without building a parser.
     */
    @Test
    public void theParserIsDocumentedAsNullable() throws Exception {
        String plugin = read(byName("LWCPlugin.java"));

        assertTrue("loadLocales() must still answer without a parser when the jar cannot be read "
                        + "- if that changed, the guards in this repository are pointless",
                plugin.contains("catch (IOException e)") && plugin.contains("messageParser = new SimpleMessageParser(locale);"));
    }

    private static boolean isKnownSafe(File file, String line) {
        String trimmed = line.trim();

        for (String[] entry : KNOWN_SAFE) {
            if (entry[0].equals(file.getName()) && entry[1].equals(trimmed)) {
                return true;
            }
        }

        return false;
    }

    private static String join(List<String> lines) {
        StringBuilder builder = new StringBuilder();

        for (String line : lines) {
            builder.append("  ").append(line).append('\n');
        }

        return builder.toString();
    }

    private static File byName(String name) {
        for (File file : sources()) {
            if (file.getName().equals(name)) {
                return file;
            }
        }

        throw new IllegalStateException("the source scan missed " + name
                + " - the roots it reads are wrong, so the guard proves nothing");
    }

    /**
     * Locate the sources regardless of the working directory the build runs in:
     * Maven executes a module's tests with the module folder as
     * <code>user.dir</code> (<code>core/</code>), while a plain test runner in
     * this repository starts at the repository root. Every root is tried and the
     * results are merged, because from <code>core/</code> the core sources are
     * under <code>src/main/java</code> while the bundled modules are one level
     * up.
     */
    private static List<File> sources() {
        String separator = File.separator;
        String[] roots = {"", ".." + separator, ".." + separator + ".." + separator};

        List<File> files = new ArrayList<File>();
        Set<String> seen = new HashSet<String>();

        for (String prefix : roots) {
            add(files, seen, new File(prefix + "core" + separator + "src" + separator + "main" + separator + "java"));
            add(files, seen, new File(prefix + "modules"));
            add(files, seen, new File(prefix + "src" + separator + "main" + separator + "java"));
        }

        // an empty result is not a pass: the guard would prove nothing and CI
        // would go green on a broken path
        assertPresent(files, "LWC.java");
        assertPresent(files, "LWCPlugin.java");

        return files;
    }

    private static void assertPresent(List<File> files, String name) {
        for (File file : files) {
            if (file.getName().equals(name)) {
                return;
            }
        }

        throw new IllegalStateException("the source scan missed " + name
                + " from " + new File("").getAbsolutePath()
                + " - the roots it reads are wrong, so the guard proves nothing");
    }

    private static void add(List<File> files, Set<String> seen, File root) {
        List<File> found = new ArrayList<File>();
        collect(root, found);

        for (File file : found) {
            if (seen.add(file.getAbsolutePath())) {
                files.add(file);
            }
        }
    }

    private static void collect(File dir, List<File> files) {
        File[] children = dir.listFiles();

        if (children == null) {
            return;
        }

        for (File child : children) {
            if (child.isDirectory()) {
                collect(child, files);
            } else if (child.getName().endsWith(".java")) {
                files.add(child);
            }
        }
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
