package com.griefcraft.io;

import org.junit.Test;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.EnumSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * Reading a backup written by an older build.
 * <p/>
 * Revision 1 stored a protection's {@code data} with {@code writeUTF()}; revision
 * 2 stores an {@code int} length and raw UTF-8 bytes, because the 16-bit length
 * of writeUTF() could not hold the access list of a busy chest. The reader now
 * follows the revision from the header - without that, every backup made before
 * the upgrade would be decoded with the wrong layout (garbage JSON, so every
 * restored protection lost its rights and flags) or fail outright.
 */
public class BackupRevisionTest {

    /** Write a revision 1 protection entry exactly the way the old code did. */
    private static void writeOldProtection(DataOutputStream out, String data) throws Exception {
        out.write((byte) 0);                 // protection marker
        out.writeInt(7);                     // id
        out.writeByte(1);                    // type: PRIVATE
        out.writeShort(54);                  // block id
        out.writeUTF("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d"); // owner
        out.writeUTF("world");               // world
        out.writeInt(10);                    // x
        out.writeShort(64);                  // y
        out.writeInt(-20);                   // z
        out.writeUTF(data);                  // data, 16-bit length
        out.writeLong(1400000000L);          // created
        out.writeLong(1500000000L);          // updated
    }

    private static File oldBackupFile(String data) throws Exception {
        File file = File.createTempFile("lwc-rev1", ".lwc");
        file.deleteOnExit();

        DataOutputStream out = new DataOutputStream(new FileOutputStream(file));
        out.writeShort(1);                   // revision 1
        out.writeLong(1400000000L);          // created
        out.write(new byte[10]);             // reserved
        writeOldProtection(out, data);
        out.close();

        return file;
    }

    @Test
    public void revisionOneIsReadWithTheOldLayout() throws Exception {
        String data = "{\"rights\":[{\"name\":\"Notch\",\"type\":1,\"rights\":1}]}";
        File file = oldBackupFile(data);

        Backup backup = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
        backup.readHeader();

        assertEquals(1, backup.getRevision());

        RestorableProtection restored = (RestorableProtection) backup.readRestorable();
        backup.close();

        assertNotNull(restored);
        assertEquals(data, restored.getData());
        assertEquals(-20, restored.getZ());
        assertEquals(1400000000L, restored.getCreated());
    }

    @Test
    public void newBackupsAreWrittenAsTheCurrentRevision() throws Exception {
        File file = File.createTempFile("lwc-rev2", ".lwc");
        file.deleteOnExit();

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.close();

        Backup reader = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
        reader.readHeader();
        int revision = reader.getRevision();
        reader.close();

        assertEquals(Backup.CURRENT_REVISION, revision);
        assertEquals(2, Backup.CURRENT_REVISION);
    }
}
