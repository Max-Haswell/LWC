package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertTrue;

/**
 * The "waiting to be flushed" flag of a history row.
 * <p/>
 * {@code History.save()} sets {@code saving = true} and then hands the row to
 * {@code protection.save()}, which only queues it when the flush thread exists.
 * That thread is null between {@code LWC.destruct()} and the next {@code load()},
 * and after a startup that never created it - so the flag stayed true for the rest
 * of the object's life, and every later {@code save()} returned at the top
 * ({@code if (!modified || saving) return;}). The row was never written, not even
 * after the database came back.
 * <p/>
 * The same flag is left set by {@code saveNow()} when the database handle is
 * already gone: the method returns before it clears {@code saving}, so the row
 * looks queued forever.
 * <p/>
 * This is a source scan, because the interesting state lives in a row that needs
 * a live database to save itself; it fails when either early exit goes back to
 * leaving the flag set.
 */
public class HistorySavingFlagSourceTest {

    @Test
    public void saveDoesNotFlagARowThatCannotBeQueued() throws Exception {
        String source = read(source());
        String save = methodBody(source, "public void save()");

        assertTrue("History.save() was not found - the scan proves nothing", save != null);

        // the flag may only be set once the flush thread is known to exist
        int threadCheck = save.indexOf("getDatabaseThread() == null");
        int setFlag = save.indexOf("this.saving = true");

        assertTrue("History.save() no longer checks the flush thread:\n" + save, threadCheck >= 0);
        assertTrue("History.save() no longer sets the saving flag:\n" + save, setFlag >= 0);
        assertTrue("History.save() sets the saving flag before it knows whether anything can queue "
                + "the row, so a null flush thread left the row marked as queued forever:\n" + save,
                threadCheck < setFlag);

        assertTrue("the early exit does not return, the row is flagged and then queued anyway:\n" + save,
                save.substring(threadCheck, setFlag).contains("return;"));
    }

    @Test
    public void saveNowClearsTheFlagWhenTheDatabaseIsGone() throws Exception {
        String source = read(source());
        String saveNow = methodBody(source, "public void saveNow()");

        assertTrue("History.saveNow() was not found - the scan proves nothing", saveNow != null);

        int nullCheck = saveNow.indexOf("getPhysicalDatabase() == null");

        assertTrue("History.saveNow() no longer checks the database handle:\n" + saveNow, nullCheck >= 0);

        int earlyReturn = saveNow.indexOf("return;", nullCheck);

        assertTrue("History.saveNow() no longer returns on a null database:\n" + saveNow, earlyReturn > nullCheck);

        String nullBranch = saveNow.substring(nullCheck, earlyReturn);

        assertTrue("History.saveNow() returns on a null database without clearing saving, so the row "
                + "is never saved again:\n" + saveNow, nullBranch.contains("this.saving = false"));

        assertTrue("the modified flag is cleared before the save is attempted:\n" + saveNow,
                saveNow.indexOf("this.modified = false") > nullCheck);
    }

    private static File source() {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "model" + File.separator + "History.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("History.java was not found from " + new File("").getAbsolutePath()
                + " - the scan would prove nothing");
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
