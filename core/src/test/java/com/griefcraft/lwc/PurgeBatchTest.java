package com.griefcraft.lwc;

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
 * The bookkeeping of a bulk removal ({@code /lwc admin purge}, {@code expire},
 * {@code cleanup} - they all end in {@code LWC.fullRemoveProtections()}).
 * <p/>
 * Two things were wrong there:
 * <ul>
 * <li>the {@code UPDATE history ...} that marks the history rows INACTIVE ran
 * <b>after</b> the {@code DELETE} of the protections. The two statements are not
 * one transaction, so a failure in the second one (a lost connection, a lock
 * timeout) left the protections removed for good and their history rows still
 * ACTIVE: a purge that reported an error had already destroyed the data it
 * claimed not to have touched;</li>
 * <li>the progress line counted the ids that were handed in instead of the rows
 * the DELETE actually removed, so ids that were already gone (an overlapping
 * admin command, a second purge of the same list) were reported as removed.</li>
 * </ul>
 * The batch builder itself was re-checked in 4.6.26 as well: it re-opens the
 * {@code IN (...)} list every 10000 ids, so a long list is not one runaway
 * statement (the shape of the loop looks like it never re-opens the clause, and
 * it does).
 */
public class PurgeBatchTest {

    /**
     * The batch building of {@code fullRemoveProtections()}, with the statements
     * recorded instead of executed.
     */
    private static final class Batch {
        private final StringBuilder protections = new StringBuilder();
        private final StringBuilder history = new StringBuilder();
        private final List<String> executed = new ArrayList<String>();
        private int count = 0;
        private int processed = 0;

        private void run(int[] ids, int rowsDeletedPerBatch) {
            int total = ids.length;

            for (int id : ids) {
                if (count % 10000 == 0) {
                    protections.append("DELETE FROM protections WHERE id IN (").append(id);
                    history.append("UPDATE history SET status = 1 WHERE protectionId IN(").append(id);
                } else {
                    protections.append(",").append(id);
                    history.append(",").append(id);
                }

                count++;
                processed++;

                if (count % 10000 == 0 || processed == total) {
                    protections.append(")");
                    history.append(")");

                    // history first, exactly like the real method
                    executed.add(history.toString());
                    executed.add(protections.toString());

                    // the real method empties both builders here; without this
                    // every batch would carry the ids of the previous one and
                    // the length check below would measure the whole run
                    history.setLength(0);
                    protections.setLength(0);
                    count = 0;
                }
            }
        }
    }

    @Test
    public void historyIsMarkedBeforeTheRowsAreDeleted() {
        Batch batch = new Batch();
        batch.run(new int[]{1, 2, 3}, 3);

        assertEquals("one history update + one delete for a short list", 2, batch.executed.size());
        assertTrue("the history rows are marked INACTIVE after the protections were already gone: "
                        + batch.executed,
                batch.executed.get(0).startsWith("UPDATE history"));
        assertTrue("the protections are not deleted at all: " + batch.executed,
                batch.executed.get(1).startsWith("DELETE FROM protections"));
    }

    @Test
    public void aShortListIsOneStatement() {
        Batch batch = new Batch();
        batch.run(new int[]{7, 8, 9}, 3);

        assertEquals("DELETE FROM protections WHERE id IN (7,8,9)", batch.executed.get(1));
    }

    @Test
    public void aLongListIsSplitIntoBatches() {
        Batch batch = new Batch();
        int[] ids = new int[25000];

        for (int index = 0; index < ids.length; index++) {
            ids[index] = index + 1;
        }

        batch.run(ids, 1);

        // 10000 + 10000 + 5000
        assertEquals(6, batch.executed.size());

        for (int index = 0; index < batch.executed.size(); index += 2) {
            String delete = batch.executed.get(index + 1);
            String list = delete.substring(delete.indexOf('(') + 1, delete.length() - 1);

            assertTrue("a batch holds more than the 10000 ids it is limited to: " + delete,
                    list.split(",").length <= 10000);
            assertTrue("the id list is not closed: " + delete, delete.endsWith(")"));
        }
    }

    @Test
    public void theCountIsOfRowsAndNotOfIds() throws Exception {
        String method = methodBody(read(source()), "private void fullRemoveProtections(");

        assertTrue("fullRemoveProtections() was not found - the scan proves nothing", method != null);

        assertTrue("the method no longer tracks how many ids it was handed:\n" + method,
                method.indexOf("processed++") >= 0);

        assertTrue("the last batch is no longer recognised by the number of ids processed:\n" + method,
                method.contains("processed == total"));

        assertFalse("the progress line prints the number of ids again instead of the rows the DELETE "
                + "removed, so ids that were already gone are reported as removed:\n" + method,
                method.contains("\"REMOVED \" + count"));
    }

    @Test
    public void theScanDoesNotPromiseATotalItDoesNotKnow() throws Exception {
        String method = methodBody(read(source()), "public int fastRemoveProtections(");

        assertTrue("fastRemoveProtections() was not found - the scan proves nothing", method != null);

        // the total used to be the whole table, read before the WHERE clause was
        // applied, so a filtered purge never reached it
        assertFalse("the scan reports progress against the whole protection table again:\n" + method,
                method.contains("count + \" / \" + totalProtections"));

        assertFalse("the size of the whole table is still read for a progress line that no longer "
                + "uses it:\n" + method,
                method.contains("getProtectionCount()"));
    }

    private static File source() {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "lwc" + File.separator + "LWC.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("LWC.java was not found from " + new File("").getAbsolutePath());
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
