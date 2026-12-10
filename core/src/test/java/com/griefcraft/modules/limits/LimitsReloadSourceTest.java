package com.griefcraft.modules.limits;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Two rules for the limits modules, checked on their source.
 * <p/>
 * <b>Group lookups must not fall back to <code>master</code> inside the loop.</b>
 * {@code LimitsModule.resolveString()}/{@code resolveInteger()} walked the
 * player's groups through {@code map()}, and {@code map()} answers with
 * {@code master.<node>} when the group does not set it. The first group without
 * the node therefore ended the search with master's value, so which limit
 * applied depended on the order the permission plugin happened to return the
 * groups in - a group that did set it could be passed over entirely.
 * <p/>
 * <b>An unlimited limit must not be counted.</b> {@code LimitsV2.hasReachedLimit()}
 * read {@code SELECT COUNT(*)} before comparing anything, so every placed block
 * ran one count for the default limit and another for the block limit even on
 * the shipped configuration, where the answer is "unlimited".
 */
public class LimitsReloadSourceTest {

    @Test
    public void groupLookupDoesNotFallBackToMasterInsideTheLoop() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/limits/LimitsModule.java"));

        String resolveString = methodBody(source, "private String resolveString(");
        String resolveInteger = methodBody(source, "private int resolveInteger(");

        assertTrue("resolveString() must exist - the scan found nothing to check", resolveString != null);
        assertTrue("resolveInteger() must exist - the scan found nothing to check", resolveInteger != null);

        assertFalse("resolveString() reads the group node through map(), which answers with master's value:\n"
                + resolveString, resolveString.contains("map(\"groups."));
        assertFalse("resolveInteger() reads the group node through map(), which answers with master's value:\n"
                + resolveInteger, resolveInteger.contains("map(\"groups."));

        // and master itself still has to be reachable after the loop
        assertTrue("resolveString() lost the master fallback altogether:\n" + resolveString,
                resolveString.contains("master."));
        assertTrue("resolveInteger() lost the master fallback altogether:\n" + resolveInteger,
                resolveInteger.contains("master."));
    }

    @Test
    public void unlimitedIsAnsweredBeforeTheCount() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/limits/LimitsV2.java"));

        String reached = methodBody(source, "public boolean hasReachedLimit(Player player, Material material)");

        assertTrue("hasReachedLimit() must exist - the scan found nothing to check", reached != null);

        int unlimitedCheck = reached.indexOf(">= UNLIMITED");
        int count = reached.indexOf("getProtectionCount(");

        assertTrue("hasReachedLimit() no longer tests for the unlimited limit:\n" + reached, unlimitedCheck > 0);
        assertTrue("the protection count is still read before the unlimited check, i.e. one COUNT(*) per "
                + "placed block even when nothing is limited:\n" + reached, count > unlimitedCheck);
    }

    /**
     * Extracts the body of a method from its declaration up to the closing brace.
     */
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

    private static File sourceFile(String path) {
        String separator = File.separator;

        for (String prefix : new String[]{"", ".." + separator, ".." + separator + ".." + separator}) {
            File file = new File(prefix + path.replace("/", separator));

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException(path + " was not found from " + new File("").getAbsolutePath());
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

    @Test
    public void theBraceScannerFindsTheRightBody() {
        String body = methodBody("void a() { int x = 1; } void b() { }", "void a()");

        assertTrue(body != null && body.contains("int x = 1"));
        assertFalse(body.contains("void b()"));
    }
}
