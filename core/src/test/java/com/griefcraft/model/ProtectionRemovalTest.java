package com.griefcraft.model;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Two invariants of the protection removal and load paths.
 * <p/>
 * <ul>
 * <li>{@code Protection.remove()} broadcasts the removal event and then does the
 * real cleanup - history status update, database delete, cache removal. A
 * module that throws inside that dispatch used to abort the rest of the method,
 * which left the protection in the database and the cache as a ghost, with its
 * related transactions still ACTIVE. The catch must stay around the dispatch,
 * and the cleanup below it must stay outside it.</li>
 * <li>{@code PhysDB.resolveProtection()} fills the object through the regular
 * setters, and every one of them sets {@code modified = true}. A protection that
 * was merely <i>read</i> therefore counted as changed, and the first
 * {@code save()} (an interaction with the chest, an access check, a history
 * save) wrote the row back with nothing different from what was on disk. Every
 * return path of the loader must mark the row clean.</li>
 * </ul>
 * The removal half is a source scan (like the other structural tests in this
 * suite); the mark-clean half is checked against a real object.
 */
public class ProtectionRemovalTest {

    /**
     * A load is not a change: a freshly loaded protection is not modified.
     */
    @Test
    public void markCleanResetsTheModifiedFlag() throws Exception {
        Protection protection = new Protection();
        protection.setOwner("Notch");

        assertTrue("the setter flags the object as modified - the test below would be meaningless otherwise",
                modifiedOf(protection));

        protection.markClean();

        assertFalse("markClean() did not drop the modified flag", modifiedOf(protection));
    }

    /**
     * The removal event broadcast is guarded, and the database/cache cleanup
     * still runs when a module throws.
     */
    @Test
    public void removalSurvivesModuleFailures() throws Exception {
        String source = read("core" + File.separator + "src" + File.separator + "main"
                + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                + File.separator + "model" + File.separator + "Protection.java");

        String body = methodBody(source, "public void remove()");

        assertNotNull("remove() was not found in the source - the scan found nothing to check", body);

        assertTrue("remove() wraps the removal event dispatch in a try block again and nothing "
                        + "catches it: a throwing module aborts the removal and leaves the protection "
                        + "in the database and the cache as a ghost",
                body.contains("try {"));

        assertTrue("remove() does not catch ModuleException around the removal event dispatch",
                body.contains("catch (ModuleException"));

        // everything after the catch must still be inside remove() and must
        // still do the cleanup: history status, database delete, cache removal
        int catchIndex = body.indexOf("catch (ModuleException");
        String afterCatch = body.substring(catchIndex);

        assertTrue("the catch is not inside remove(): the database and cache cleanup below it "
                        + "must not be inside the guarded region",
                afterCatch.contains("removeCache()")
                        && afterCatch.contains("checkAndSaveHistory()"));
    }

    /**
     * Every return path of the loader marks the row clean, so a read does not
     * become a write.
     */
    @Test
    public void loadedProtectionsAreClean() throws Exception {
        String source = read("core" + File.separator + "src" + File.separator + "main"
                + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                + File.separator + "sql" + File.separator + "PhysDB.java");

        String body = methodBody(source, "public Protection resolveProtection(ResultSet set)");

        assertNotNull("resolveProtection(ResultSet) was not found - the scan found nothing to check", body);

        // five return paths, one markClean per path
        int markCleanCalls = countOccurrences(body, "protection.markClean()");
        int returns = countOccurrences(body, "return protection;");

        assertEquals("every return path of resolveProtection() must mark the row clean: found "
                        + markCleanCalls + " markClean() calls for " + returns + " returns",
                returns, markCleanCalls);
    }

    private static boolean modifiedOf(Protection protection) throws Exception {
        Field field = Protection.class.getDeclaredField("modified");
        field.setAccessible(true);
        return ((Boolean) field.get(protection)).booleanValue();
    }

    private static int countOccurrences(String source, String needle) {
        int count = 0;
        int index = 0;

        while ((index = source.indexOf(needle, index)) >= 0) {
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

    private static String read(String relativePath) throws Exception {
        List<String> prefixes = new ArrayList<String>();
        prefixes.add("");
        prefixes.add(".." + File.separator);
        prefixes.add(".." + File.separator + ".." + File.separator);

        for (String prefix : prefixes) {
            File file = new File(prefix + relativePath);

            if (file.isFile()) {
                StringBuilder builder = new StringBuilder();
                byte[] bytes = new byte[(int) file.length()];

                try (FileInputStream in = new FileInputStream(file)) {
                    int read;

                    while ((read = in.read(bytes)) > 0) {
                        builder.append(new String(bytes, 0, read, java.nio.charset.StandardCharsets.UTF_8));
                    }
                }

                return builder.toString();
            }
        }

        throw new IllegalStateException("file not found from " + new File("").getAbsolutePath());
    }
}
