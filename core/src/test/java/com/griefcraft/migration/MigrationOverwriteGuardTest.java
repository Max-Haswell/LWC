package com.griefcraft.migration;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Converting one database into another must not overwrite what is already in the
 * target.
 * <p/>
 * The conversion copies row ids: {@code Protection.saveNow()} ends in
 * {@code PhysDB.saveProtection()}, which writes
 * {@code REPLACE INTO protections (id, ...)}. On a target that already holds
 * protections, an id present in both databases makes {@code REPLACE} delete the
 * row that was already there and put the source row in its place. The protection
 * that was in the target - its owner, its rights, its flags - is gone, and
 * nothing in the log says so: the expected and the found number of rows agree,
 * because each id exists exactly once afterwards, so the post-conversion count
 * check (see {@link MigrationCountCheckTest}) cannot see it either.
 * <p/>
 * {@code migrate()} now refuses a non-empty target and says why, which leaves the
 * operator with the data they still have instead of silently trading it for the
 * data they were converting to.
 */
public class MigrationOverwriteGuardTest {

    /**
     * The decision {@code migrate()} takes before it writes anything.
     *
     * @param targetProtections rows already in the target database
     * @return TRUE when the conversion is allowed to start
     */
    private static boolean allowed(int targetProtections) {
        return targetProtections == 0;
    }

    /**
     * What {@code REPLACE INTO ... (id, ...)} does to a target that already holds
     * that id, modelled as the rows the target ends up with.
     */
    private static List<String> replace(List<String> target, int id, String row) {
        List<String> result = new ArrayList<String>();

        for (String existing : target) {
            if (!existing.startsWith(id + ":")) {
                result.add(existing);
            }
        }

        result.add(row);

        return result;
    }

    @Test
    public void anEmptyTargetIsConverted() {
        assertTrue(allowed(0));
    }

    @Test
    public void aNonEmptyTargetIsRefused() {
        assertFalse("the conversion overwrites the rows of a target that is not empty", allowed(1));
        assertFalse(allowed(1200));
    }

    @Test
    public void replaceLosesTheRowThatWasAlreadyThere() {
        List<String> target = new ArrayList<String>();
        target.add("1:owner=Alice");
        target.add("2:owner=Bob");

        // id 1 also exists in the database being converted from
        List<String> after = replace(target, 1, "1:owner=Charlie");

        assertEquals("the target gained or lost a row", 2, after.size());
        assertTrue("the source row did not arrive: " + after, after.contains("1:owner=Charlie"));
        assertFalse("the overwritten row is still there - then REPLACE is safe after all: " + after,
                after.contains("1:owner=Alice"));
    }

    @Test
    public void theGuardIsInTheSource() throws Exception {
        String source = read(source());

        String body = methodBody(source, "public boolean migrate(");

        assertTrue("DatabaseMigrator.migrate() was not found - the scan proves nothing", body != null);

        assertTrue("the target is no longer counted before the conversion:\n" + body,
                body.indexOf("int startProtections") >= 0);

        int guard = body.indexOf("if (startProtections > 0)");

        assertTrue("a non-empty target is no longer refused; the conversion then overwrites the rows "
                + "that are already there:\n" + body, guard >= 0);

        // the refusal has to come before the first write
        int firstSave = body.indexOf("protection.saveNow()");

        assertTrue("the guard sits after the first write:\n" + body, firstSave < 0 || guard < firstSave);
    }

    private static File source() {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "migration" + File.separator + "DatabaseMigrator.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("DatabaseMigrator.java was not found from " + new File("").getAbsolutePath());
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

        for (int index = open; index < source.length(); index++) {
            char current = source.charAt(index);

            if (current == '{') {
                depth++;
            } else if (current == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, index + 1);
                }
            }
        }

        return source.substring(open);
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
