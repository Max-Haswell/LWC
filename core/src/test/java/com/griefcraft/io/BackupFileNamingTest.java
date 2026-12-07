package com.griefcraft.io;

import org.junit.Test;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The file a new backup is written to.
 * <p/>
 * The default backup name only has minute resolution
 * ("MM-dd-yyyy-HHmm"), so a scheduled backup and an admin running
 * {@code /lwc admin backup create} in the same minute asked for the same path.
 * The second FileOutputStream truncated the file the first thread was still
 * writing and both threads then appended to one file: an unreadable backup, and
 * the earlier backup destroyed.
 */
public class BackupFileNamingTest {

    private static File emptyFolder() throws Exception {
        File dir = File.createTempFile("lwc-backups", "");

        if (!dir.delete() || !dir.mkdirs()) {
            throw new IllegalStateException("could not create " + dir);
        }

        dir.deleteOnExit();

        return dir;
    }

    @Test
    public void freeNameIsUsedAsIs() throws Exception {
        File folder = emptyFolder();

        assertEquals(new File(folder, "12-07-2026-1400.lwc.gz"),
                BackupManager.nextFreeFile(folder, "12-07-2026-1400", ".lwc.gz"));
    }

    @Test
    public void takenNameGetsASuffix() throws Exception {
        File folder = emptyFolder();
        File first = BackupManager.nextFreeFile(folder, "12-07-2026-1400", ".lwc");

        // the first name is free, so it was handed out; once the file exists
        // the next call must not return the same path, which is what happened
        // before
        assertTrue(first.createNewFile());

        File second = BackupManager.nextFreeFile(folder, "12-07-2026-1400", ".lwc");

        assertEquals(new File(folder, "12-07-2026-1400-1.lwc"), second);
        second.createNewFile();

        assertEquals(new File(folder, "12-07-2026-1400-2.lwc"),
                BackupManager.nextFreeFile(folder, "12-07-2026-1400", ".lwc"));
    }

    @Test
    public void sameMinuteBackupsDoNotCollide() throws Exception {
        File folder = emptyFolder();
        String name = "12-07-2026-1400";

        File first = BackupManager.nextFreeFile(folder, name, ".lwc");
        first.createNewFile();

        File second = BackupManager.nextFreeFile(folder, name, ".lwc");

        assertFalse(first.getAbsolutePath().equals(second.getAbsolutePath()));
    }
}
