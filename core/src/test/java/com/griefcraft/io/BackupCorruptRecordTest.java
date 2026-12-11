package com.griefcraft.io;

import org.junit.Test;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.EnumSet;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * A damaged backup file must be reported, not decoded.
 * <p/>
 * Both counts in the block record were written with a 16-bit length and read
 * back without any range check: a negative item count made the loop skip every
 * item (the block was silently restored empty), and a large one walked past the
 * end of the frame into the next record. The protection record's data length is
 * a full {@code int}, so a truncated one could name almost 2 GiB and
 * {@code new byte[dataLength]} threw an {@code OutOfMemoryError} - an Error,
 * which the restore's {@code catch (IOException)} / {@code catch
 * (RuntimeException)} do not see, in the middle of {@code /lwc admin restore}.
 */
public class BackupCorruptRecordTest {

    /** Writes the body of the file after the header. */
    private interface Tail {
        void write(DataOutputStream out) throws Exception;
    }

    private static File backupFile(Tail tail) throws Exception {
        File file = File.createTempFile("lwc-corrupt", ".lwc");
        file.deleteOnExit();

        DataOutputStream out = new DataOutputStream(new FileOutputStream(file));
        out.writeShort(Backup.CURRENT_REVISION);
        out.writeLong(1400000000L);
        out.write(new byte[10]);

        tail.write(out);
        out.close();

        return file;
    }

    private static Backup reader(File file) throws IOException {
        return new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
    }

    @Test
    public void aNegativeItemCountIsRefused() throws Exception {
        File file = backupFile(new Tail() {
            public void write(DataOutputStream out) throws Exception {
                out.write((byte) 1);            // block marker
                out.writeShort(54);             // id
                out.writeUTF("world");          // world
                out.writeInt(10);               // x
                out.writeShort(64);             // y
                out.writeInt(-20);              // z
                out.write((byte) 0);            // data
                out.writeShort(-5);             // item count
            }
        });

        Backup backup = reader(file);

        try {
            backup.readHeader();
            backup.readRestorable();
            fail("a negative item count used to restore the block as if it were empty");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("item count"));
        } finally {
            backup.close();
        }
    }

    @Test
    public void anItemCountBeyondAnyInventoryIsRefused() throws Exception {
        File file = backupFile(new Tail() {
            public void write(DataOutputStream out) throws Exception {
                out.write((byte) 1);
                out.writeShort(54);
                out.writeUTF("world");
                out.writeInt(10);
                out.writeShort(64);
                out.writeInt(-20);
                out.write((byte) 0);
                out.writeShort(30000);
            }
        });

        Backup backup = reader(file);

        try {
            backup.readHeader();
            backup.readRestorable();
            fail("a count past every inventory this build can restore into is a damaged file");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("item count"));
        } finally {
            backup.close();
        }
    }

    @Test
    public void anImplausibleDataLengthIsRefusedBeforeAllocating() throws Exception {
        File file = backupFile(new Tail() {
            public void write(DataOutputStream out) throws Exception {
                out.write((byte) 0);            // protection marker
                out.writeInt(7);                // id
                out.writeByte(1);               // type
                out.writeShort(54);             // block id
                out.writeUTF("owner");          // owner
                out.writeUTF("world");          // world
                out.writeInt(10);               // x
                out.writeShort(64);             // y
                out.writeInt(-20);              // z
                out.writeInt(Integer.MAX_VALUE); // data length
            }
        });

        Backup backup = reader(file);

        try {
            backup.readHeader();
            backup.readRestorable();
            fail("a length that names 2 GiB must not be allocated");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("data length"));
        } finally {
            backup.close();
        }
    }

    @Test
    public void anOrdinaryBlockStillReadsBack() throws Exception {
        // the guard must not reject a real record
        File file = File.createTempFile("lwc-block", ".lwc");
        file.deleteOnExit();

        RestorableBlock block = new RestorableBlock();
        block.setId(54);
        block.setWorld("world");
        block.setX(10);
        block.setY(64);
        block.setZ(-20);
        block.setData(2);

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.writeRestorable(block);
        writer.close();

        Backup backup = reader(file);
        backup.readHeader();

        RestorableBlock restored = (RestorableBlock) backup.readRestorable();
        backup.close();

        assertTrue(restored != null && restored.getX() == 10 && restored.getItems().isEmpty());
    }
}
