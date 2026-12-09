package com.griefcraft.util;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * {@code String.split(String)} compiles its argument as a regular expression, and
 * every place that used to call it with {@code " "} was splitting text a player
 * typed: the password of {@code /lwc -c password}, the access list of
 * {@code /cmodify}, a name in {@code /lwc admin purge}, a bind value of
 * {@code /lwc admin locale}, the old values of {@code lwc.properties} during the
 * config conversion. A password such as {@code a.*b} made the split throw
 * PatternSyntaxException out of the interaction handler, and {@code a|b} was
 * silently cut in two, so only part of the password was stored - a protection
 * whose password the player could never type again.
 * <p/>
 * The fix is {@link StringUtil#splitLiteral(String, String)}. This test reads the
 * sources and fails if a plain {@code split(" ")} (or {@code split(",")}) comes
 * back on a command/configuration path.
 * <p/>
 * Deliberately not flagged: splitting text this code produced itself (a
 * {@code StringBuilder} of coordinates, a version string), and the regex splits
 * that are meant to be patterns.
 */
public class LiteralSplitSourceTest {

    /**
     * Files that legitimately still split on a one-character separator, with the
     * reason. Empty: every such call site was player or configuration text.
     */
    private static final String[][] KNOWN_SAFE = {};

    private static final String[] SPLIT_PATTERNS = {
            ".split(\" \")",
            ".split(\",\")"
    };

    @Test
    public void noPlayerTextIsSplitAsARegex() throws Exception {
        List<String> offenders = new ArrayList<String>();

        for (File file : sources()) {
            String source = read(file);

            for (String pattern : SPLIT_PATTERNS) {
                int index = source.indexOf(pattern);

                while (index >= 0) {
                    int line = lineOf(source, index);
                    String lineText = source.substring(source.lastIndexOf('\n', index) + 1,
                            source.indexOf('\n', index) < 0 ? source.length() : source.indexOf('\n', index));

                    String trimmed = lineText.trim();

                    // the javadoc of the helper itself explains the old call, and
                    // a comment cannot execute anything
                    if (trimmed.startsWith("*") || trimmed.startsWith("//")) {
                        index = source.indexOf(pattern, index + 1);
                        continue;
                    }

                    if (!isKnownSafe(file.getName(), lineText)) {
                        offenders.add(file.getName() + ":" + line + "  " + lineText.trim());
                    }

                    index = source.indexOf(pattern, index + 1);
                }
            }
        }

        assertEquals("player/configuration text must be split with "
                        + "StringUtil.splitLiteral(): " + offenders,
                0, offenders.size());
    }

    @Test
    public void splitLiteralIsUsedByTheCommandPaths() throws Exception {
        String[][] expected = {
                {"lwc", "LWCPlugin.java"},
                {"modules" + File.separator + "create", "CreateModule.java"},
                {"modules" + File.separator + "modify", "ModifyModule.java"},
                {"modules" + File.separator + "admin", "AdminPurge.java"},
                {"modules" + File.separator + "admin", "AdminLocale.java"},
                {"migration", "ConfigPost300.java"},
                {"util", "TimeUtil.java"}
        };

        for (String[] entry : expected) {
            File file = find(entry[0] + File.separator + entry[1]);

            assertNotNull(entry[1] + " was not found - the scan proves nothing", file);

            assertTrue(entry[1] + " no longer splits with StringUtil.splitLiteral(): "
                            + "the argument comes from the command line and would be a regex again",
                    read(file).contains("StringUtil.splitLiteral("));
        }
    }

    @Test
    public void theHelperKeepsEveryPiece() {
        assertEquals(2, StringUtil.splitLiteral("a b", " ").length);
        assertEquals(2, StringUtil.splitLiteral("a.b", ".").length);
    }

    private static boolean isKnownSafe(String fileName, String lineText) {
        for (String[] entry : KNOWN_SAFE) {
            if (entry[0].equals(fileName) && lineText.contains(entry[1])) {
                return true;
            }
        }

        return false;
    }

    private static int lineOf(String source, int index) {
        int line = 1;

        for (int i = 0; i < index && i < source.length(); i++) {
            if (source.charAt(i) == '\n') {
                line++;
            }
        }

        return line;
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), Charset.forName("UTF-8"));
    }

    private static List<File> sources() throws IOException {
        List<File> sources = new ArrayList<File>();
        File root = sourceRoot();

        collect(new File(root, "core" + File.separator + "src" + File.separator + "main"
                + File.separator + "java"), sources);
        collect(new File(root, "modules" + File.separator + "economy" + File.separator + "src"
                + File.separator + "main" + File.separator + "java"), sources);

        assertFalse("no sources found - the scan proves nothing", sources.isEmpty());

        return sources;
    }

    /**
     * Maven runs the tests of the core module with user.dir = core/, so the
     * repository root is not the working directory.
     */
    private static File sourceRoot() {
        File directory = new File(System.getProperty("user.dir"));

        for (int depth = 0; depth < 4 && directory != null; depth++) {
            if (new File(directory, "core" + File.separator + "src").isDirectory()
                    && new File(directory, "modules").isDirectory()) {
                return directory;
            }

            directory = directory.getParentFile();
        }

        throw new IllegalStateException("could not locate the repository root from "
                + System.getProperty("user.dir"));
    }

    private static File find(String relative) throws IOException {
        File file = new File(sourceRoot(), "core" + File.separator + "src" + File.separator + "main"
                + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                + File.separator + relative);

        return file.isFile() ? file : null;
    }

    private static void collect(File directory, List<File> out) {
        File[] files = directory.listFiles();

        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.isDirectory()) {
                collect(file, out);
            } else if (file.getName().endsWith(".java")) {
                out.add(file);
            }
        }
    }
}
