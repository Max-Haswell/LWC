package com.griefcraft.io;

import com.griefcraft.model.Protection;
import org.junit.Test;

import java.io.File;
import java.util.EnumSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

/**
 * A protection whose {@code data} does not fit into a 16-bit length.
 * <p/>
 * The backup format stored the JSON in a {@code writeUTF()} string, which holds
 * at most 65535 bytes. The JSON repeats the name of every entry on the access
 * list, and a UUID plus its key costs ~70 bytes - so a chest with a few hundred
 * people on it (a faction base, a shop) went over: writing the backup threw
 * "encoded string too long: N bytes" from inside writeRestorable(), with the
 * file already half written.
 */
public class BackupLongDataTest {

    /** A data string well past the 65535 byte limit of writeUTF(). */
    private static String longData() {
        StringBuilder data = new StringBuilder("{\"rights\":[");

        for (int index = 0; index < 1200; index++) {
            if (index > 0) {
                data.append(',');
            }

            data.append("{\"name\":\"0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d\",\"type\":1,\"rights\":1}");
        }

        return data.append("]}").toString();
    }

    private static RestorableProtection protection(String data) {
        Protection protection = new Protection();
        protection.setId(4);
        protection.setBlockId(54);
        protection.setType(Protection.Type.PRIVATE);
        protection.setWorld("world");
        protection.setOwner("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d");
        protection.setX(1);
        protection.setY(2);
        protection.setZ(3);

        RestorableProtection restorable = RestorableProtection.wrapProtection(protection);
        restorable.setData(data);

        return restorable;
    }

    @Test
    public void dataLongerThanSixtyFourKilobytesSurvivesTheRoundTrip() throws Exception {
        String data = longData();

        // sanity: this is the case writeUTF() could not store
        assertEquals(true, data.getBytes("UTF-8").length > 65535);

        File file = File.createTempFile("lwc-long-data", ".lwc");
        file.deleteOnExit();

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.writeRestorable(protection(data));
        writer.close();

        Backup reader = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
        reader.readHeader();
        RestorableProtection restored = (RestorableProtection) reader.readRestorable();
        reader.close();

        assertNotNull(restored);
        assertEquals(data.length(), restored.getData().length());
        assertEquals(true, data.equals(restored.getData()));
    }

    @Test
    public void ordinaryDataStillRoundTrips() throws Exception {
        String data = "{\"rights\":[],\"flags\":[{\"id\":1}]}";

        File file = File.createTempFile("lwc-short-data", ".lwc");
        file.deleteOnExit();

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.writeRestorable(protection(data));
        writer.close();

        Backup reader = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
        reader.readHeader();
        RestorableProtection restored = (RestorableProtection) reader.readRestorable();
        reader.close();

        assertNotNull(restored);
        assertEquals(data, restored.getData());
    }

    @Test
    public void emptyDataIsWrittenAsEmpty() throws Exception {
        File file = File.createTempFile("lwc-no-data", ".lwc");
        file.deleteOnExit();

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.writeRestorable(protection(null));
        writer.close();

        Backup reader = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
        reader.readHeader();
        RestorableProtection restored = (RestorableProtection) reader.readRestorable();
        reader.close();

        assertNotNull(restored);
        assertEquals("", restored.getData());
    }
}
