package com.griefcraft.lwc;

import org.junit.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A guard against the "answered null, dereferenced anyway" family.
 * <p/>
 * Most of the defects found in the last few audit passes were one shape:
 * <ul>
 * <li>{@code lwc.wrapPlayer(sender)} answers <b>null</b> for the console and for
 * a command block (that is its documented behaviour), and four modules called
 * {@code player.hasMode(...)} / {@code player.getName()} on the result;</li>
 * <li>{@code player.getAction(name)} answers <b>null</b> once the action is gone,
 * and {@code event.hasAction(name)} is a <i>snapshot</i> of the names taken
 * before the event was dispatched - so "the event says the action is there" does
 * not mean the lookup finds it;</li>
 * <li>{@code event.getProtection()} is nullable and was read without a check.</li>
 * </ul>
 * Each of those was fixed where it was found, one module per pass. This test
 * walks the sources and fails when an unguarded use appears, so a new change
 * cannot quietly bring the same crash back.
 * <p/>
 * It is a source scan, not a compiler: it takes an assignment from one of the
 * nullable calls and requires a null test on that variable before the end of the
 * enclosing block. A site that is genuinely safe needs an explicit entry in
 * {@link #KNOWN_SAFE} together with the reason - and an entry that is no longer
 * needed fails the build as well, so the list cannot rot.
 */
public class NullGuardSourceTest {

    /**
     * Assignments that are dereferenced without a null test, with the reason it
     * cannot be null there. Every entry is re-checked by the second test: once
     * the source no longer contains the line, the entry has to be removed.
     */
    private static final String[][] KNOWN_SAFE = {
            // the sender was checked with "instanceof Player" a few lines above
            {"AdminForceOwner.java", "LWCPlayer player = lwc.wrapPlayer(sender);"},
            {"ConfirmModule.java", "LWCPlayer lwcPlayer = lwc.wrapPlayer(sender);"},
            {"ConfirmModule.java", "Action action = lwcPlayer.getAction(\"confirm\");"},
            {"FixModule.java", "LWCPlayer player = lwc.wrapPlayer(event.getSender());"},
            {"FreeModule.java", "final LWCPlayer player = lwc.wrapPlayer(sender);"},
            {"InfoModule.java", "LWCPlayer player = lwc.wrapPlayer(sender);"},
            {"ModifyModule.java", "LWCPlayer player = lwc.wrapPlayer(sender);"},
            {"OwnersModule.java", "LWCPlayer player = lwc.wrapPlayer(sender);"},
            {"UnlockModule.java", "LWCPlayer player = lwc.wrapPlayer(sender);"},
            // the event always carries the player who interacted
            {"LWCMCPCSupport.java", "LWCPlayer player = lwc.wrapPlayer(bPlayer);"},
            {"LWCPlayerListener.java", "LWCPlayer lwcPlayer = lwc.wrapPlayer(player);"},
            {"AdminForceOwner.java", "LWCPlayer player = lwc.wrapPlayer(event.getPlayer());"},
            {"CreateModule.java", "LWCPlayer player = lwc.wrapPlayer(event.getPlayer());"},
            {"FixModule.java", "LWCPlayer player = lwc.wrapPlayer(event.getPlayer());"},
            {"BaseFlagModule.java", "LWCPlayer player = lwc.wrapPlayer(event.getPlayer());"},
            // the map is only read straight after the (matching) argument check
            {"BaseFlagModule.java", "Action action = player.getAction(\"flag\");"},
            {"DropTransferModule.java", "LWCPlayer player = lwc.wrapPlayer(bPlayer);"},
            {"ModifyModule.java", "LWCPlayer player = lwc.wrapPlayer(event.getPlayer());"},
            {"OwnersModule.java", "LWCPlayer player = lwc.wrapPlayer(event.getPlayer());"},
            // the player comes from an online event or from PlayerDropItemEvent
            {"HistoryModule.java", "LWCPlayer lwcPlayer = lwc.wrapPlayer(player);"},
            // the economy module only runs for an online player it already holds
            {"EconomyModule.java", "LWCPlayer lwcPlayer = lwc.wrapPlayer(player);"},
            // the sender was checked with "instanceof Player" a few lines above
            {"CreateModule.java", "LWCPlayer player = lwc.wrapPlayer(sender);"},
    };

    private static final String[] NULLABLE_CALLS = {
            ".wrapPlayer(",
            ".getAction(",
    };

    @Test
    public void wrappedPlayersAndActionsAreNullChecked() throws Exception {
        List<String> offenders = new ArrayList<String>();

        for (File file : sources()) {
            String[] lines = read(file).split("\n");

            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];

                if (!assignmentOf(line)) {
                    continue;
                }

                String variable = variableOf(line);

                if (variable == null || hasNullCheck(lines, i, variable) || isKnownSafe(file, line)) {
                    continue;
                }

                offenders.add(file.getName() + ":" + (i + 1) + " -> " + line.trim());
            }
        }

        assertTrue("these assignments are dereferenced without a null check "
                        + "(wrapPlayer() is null for the console, getAction() is null once the action is gone). "
                        + "Add the check, or a justified entry in KNOWN_SAFE:\n"
                        + join(offenders),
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

    @Test
    public void theGuardKnowsItsOwnSilence() {
        // if the patterns below stop matching, the test above passes for the
        // wrong reason
        assertTrue(assignmentOf("        LWCPlayer player = lwc.wrapPlayer(sender);"));
        assertTrue(assignmentOf("Action action = player.getAction(\"create\");"));
        assertFalse(assignmentOf("        if (player == null) {"));
        assertFalse(assignmentOf("lwc.sendLocale(player, \"lwc.onlyrealplayers\");"));
        assertFalse(assignmentOf("if (player.getAction(\"x\") == null) {"));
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

    private static boolean assignmentOf(String line) {
        int equals = line.indexOf('=');

        if (equals < 0) {
            return false;
        }

        // "==" is a comparison, not an assignment
        if (equals + 1 < line.length() && line.charAt(equals + 1) == '=') {
            return false;
        }

        if (equals > 0 && line.charAt(equals - 1) == '!') {
            return false;
        }

        String right = line.substring(equals + 1);

        for (String call : NULLABLE_CALLS) {
            if (right.contains(call)) {
                return true;
            }
        }

        return false;
    }

    private static String variableOf(String line) {
        int equals = line.indexOf('=');
        String left = line.substring(0, equals).trim();

        if (left.startsWith("final ")) {
            left = left.substring("final ".length()).trim();
        }

        int space = left.lastIndexOf(' ');

        if (space >= 0) {
            left = left.substring(space + 1);
        }

        if (left.isEmpty() || !left.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            return null;
        }

        return left;
    }

    /**
     * Look for a null test on the variable before the end of the enclosing
     * block.
     */
    private static boolean hasNullCheck(String[] lines, int assignment, String variable) {
        String pattern = "\\b" + variable + "\\s*(==|!=)\\s*null";

        if (lines[assignment].matches(".*" + pattern + ".*")) {
            return true;
        }

        for (int i = assignment + 1; i < lines.length; i++) {
            String line = lines[i];

            if (line.matches(".*" + pattern + ".*")) {
                return true;
            }

            if (line.trim().startsWith("}")) {
                return false;
            }
        }

        return false;
    }

    /**
     * Files that the scan has to read before a failed scan means something.
     */
    private static final String[] MUST_CONTAIN = {
            "LWC.java",
            "CreateModule.java",
            "FreeModule.java",
    };

    /**
     * Locate the sources regardless of the working directory the build runs in:
     * Maven executes a module's tests with the module folder as <code>user.dir</code>
     * (<code>core/</code>), while the plain test runner in this repository
     * starts at the repository root. Skipping the scan when nothing is found
     * would make the guard silently pass in CI, which is exactly what went
     * wrong the first time it ran there.
     */
    private static List<File> sources() {
        String[] roots = {
                "",
                ".." + File.separator,
                ".." + File.separator + ".." + File.separator,
        };

        List<File> files = new ArrayList<File>();
        java.util.Set<String> seen = new java.util.HashSet<String>();

        // every root is tried and the results are merged: from core/ the core
        // sources are under src/main/java while the modules are one level up,
        // and no single root holds both
        for (String prefix : roots) {
            String separator = File.separator;

            add(files, seen, new File(prefix + "core" + separator + "src" + separator + "main" + separator + "java"));
            add(files, seen, new File(prefix + "modules"));
            add(files, seen, new File(prefix + "src" + separator + "main" + separator + "java"));
            add(files, seen, new File(prefix + ".." + separator + "modules"));
        }

        // an empty result is not a pass: the guard would then prove nothing and
        // CI would go green on a broken path (that is what happened the first
        // time it ran there)
        assertContents(files);

        return files;
    }

    /**
     * Collect a folder into the list, skipping files that were already found
     * through another root.
     */
    private static void add(List<File> files, java.util.Set<String> seen, File root) {
        List<File> found = new ArrayList<File>();
        collect(root, found);

        for (File file : found) {
            if (seen.add(file.getAbsolutePath())) {
                files.add(file);
            }
        }
    }

    private static void assertContents(List<File> files) {
        for (String name : MUST_CONTAIN) {
            boolean found = false;

            for (File file : files) {
                if (file.getName().equals(name)) {
                    found = true;
                    break;
                }
            }

            if (!found) {
                throw new IllegalStateException("the source scan missed " + name
                        + " - the roots it reads are wrong, so the guard proves nothing");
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
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        java.io.InputStream in = new java.io.FileInputStream(file);

        try {
            byte[] buffer = new byte[4096];
            int read;

            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            in.close();
        }

        return new String(out.toByteArray(), "UTF-8");
    }

    private static String join(List<String> values) {
        StringBuilder builder = new StringBuilder();

        for (String value : values) {
            builder.append("  ").append(value).append("\n");
        }

        return builder.toString();
    }
}
