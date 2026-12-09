package com.griefcraft.io;

import org.junit.Test;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.EnumSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

/**
 * The order of the header and the records.
 * <p/>
 * A backup's revision decides how every record is laid out (revision 1 used
 * {@code writeUTF()} for a protection's data, revision 2 an int length and raw
 * bytes). {@code Backup.revision} was initialised to {@link Backup#CURRENT_REVISION}
 * and only overwritten by {@code readHeader()}, so a reader that asked for a
 * record first decoded an old file with the current layout - and the 16-bit
 * length of {@code writeUTF()} looks like a plausible int length, so nothing
 * failed: the data came back as garbage and every restored protection lost its
 * rights and flags.
 * <p/>
 * Reading without a header is a contract violation and now says so; a version 1
 * file still restores correctly through the documented path.
 */
public class BackupHeaderOrderTest {

    /** A revision 1 file: header, then one protection with the old layout. */
    private static File oldBackupFile() throws Exception {
        File file = File.createTempFile("lwc-header-order", ".lwc");
        file.deleteOnExit();

        DataOutputStream out = new DataOutputStream(new FileOutputStream(file));
        out.writeShort(1);                   // revision 1
        out.writeLong(1400000000L);          // created
        out.write(new byte[10]);             // reserved
        out.write((byte) 0);                 // protection marker
        out.writeInt(7);                     // id
        out.writeByte(1);                    // type: PRIVATE
        out.writeShort(54);                  // block id
        out.writeUTF("owner-uuid");          // owner
        out.writeUTF("world");               // world
        out.writeInt(10);                    // x
        out.writeShort(64);                  // y
        out.writeInt(-20);                   // z
        out.writeUTF("{\"rights\":[]}");     // data, 16-bit length
        out.writeLong(1400000000L);          // created
        out.writeLong(1500000000L);          // updated
        out.close();

        return file;
    }

    @Test
    public void aRecordCannotBeReadBeforeTheHeader() throws Exception {
        File file = oldBackupFile();
        Backup backup = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));

        try {
            backup.readRestorable();

            fail("readRestorable() answered before readHeader(), i.e. it decoded by the "
                    + "revision this build writes instead of the one in the file");
        } catch (IOException expected) {
            assertEquals("the failure has to name the missing header, otherwise it reads "
                            + "like a corrupt file",
                    true, expected.getMessage().contains("readHeader"));
        } finally {
            backup.close();
        }
    }

    @Test
    public void anOldFileStillRestoresAfterTheHeader() throws Exception {
        File file = oldBackupFile();
        Backup backup = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));

        try {
            backup.readHeader();

            RestorableProtection protection = (RestorableProtection) backup.readRestorable();

            assertNotNull(protection);
            assertEquals("revision 1 data has to be read with the writeUTF() layout",
                    "{\"rights\":[]}", protection.getData());
            assertEquals(7, protection.getId());
        } finally {
            backup.close();
        }
    }

    @Test
    public void aWrittenFileCarriesItsHeader() throws Exception {
        File file = File.createTempFile("lwc-header-written", ".lwc");
        file.deleteOnExit();

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.close();

        // a record has to be accepted right after writing the header, because
        // that is the order createBackup() uses
        Backup reader = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));

        try {
            reader.readHeader();
            assertEquals(Backup.CURRENT_REVISION, reader.getRevision());
        } finally {
            reader.close();
        }

        // and a file whose records follow the header must read back empty
        assertEquals(null, readFirst(file));
    }

    private static Restorable readFirst(File file) throws Exception {
        Backup backup = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));

        try {
            backup.readHeader();

            return backup.readRestorable();
        } finally {
            backup.close();
        }
    }
}
