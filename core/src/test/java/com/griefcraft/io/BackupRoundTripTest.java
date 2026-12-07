package com.griefcraft.io;

import com.griefcraft.model.Protection;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.Test;

import java.io.File;
import java.util.EnumSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Writing and reading a backup file without a running server.
 * <p/>
 * These exist because a backup used to be written incorrectly: the protection
 * type was written from {@link Restorable#getType()} (always 0, the "this is a
 * protection" marker), so every restored protection came back as PUBLIC and
 * every PASSWORD protection lost its password along with all rights and flags.
 */
public class BackupRoundTripTest {

    private static Protection protection(Protection.Type type, String password) {
        Protection protection = new Protection();
        protection.setId(17);
        protection.setBlockId(54);
        protection.setType(type);
        protection.setWorld("world");
        protection.setOwner("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d");
        protection.setPassword(password);
        protection.setX(10);
        protection.setY(64);
        protection.setZ(-20);
        protection.setCreation("2013-04-05 06:07:08");
        protection.setLastAccessed(1400000000L);

        // what saveNow() does before the data goes to the database, and what the
        // backup therefore sees for a protection that has been saved once
        protection.encodeRights();
        protection.encodeFlags();

        return protection;
    }

    @Test
    public void protectionTypeSurvivesTheFile() throws Exception {
        File file = File.createTempFile("lwc-backup", ".lwc");
        file.deleteOnExit();

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.writeRestorable(RestorableProtection.wrapProtection(protection(Protection.Type.PASSWORD, "secret")));
        writer.close();

        Backup reader = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
        reader.readHeader();
        RestorableProtection restored = (RestorableProtection) reader.readRestorable();
        reader.close();

        assertNotNull(restored);
        // this used to be 0 (PUBLIC) for every protection in the file
        assertEquals(Protection.Type.PASSWORD.ordinal(), restored.getProtectionType());
        assertEquals(54, restored.getBlockId());
        assertEquals(10, restored.getX());
        assertEquals(-20, restored.getZ());
        assertEquals(1400000000L, restored.getUpdated());
    }

    @Test
    public void passwordTravelsInsideTheData() throws Exception {
        RestorableProtection restorable = RestorableProtection.wrapProtection(protection(Protection.Type.PASSWORD, "secret"));

        assertNotNull(restorable);

        Object parsed = new JSONParser().parse(restorable.getData());

        assertTrue(parsed instanceof JSONObject);
        // the backup file has no password field of its own, so the restore step
        // takes it from here instead of writing the whole JSON into the column
        assertEquals("secret", ((JSONObject) parsed).get("password"));
    }

    @Test
    public void emptyPasswordIsNotStored() throws Exception {
        RestorableProtection restorable = RestorableProtection.wrapProtection(protection(Protection.Type.PRIVATE, null));

        assertNotNull(restorable);

        JSONObject parsed = (JSONObject) new JSONParser().parse(restorable.getData());

        assertNull(parsed.get("password"));
    }

    @Test
    public void rightsAndFlagsAreWrittenAsJsonArrays() throws Exception {
        RestorableProtection restorable = RestorableProtection.wrapProtection(protection(Protection.Type.PRIVATE, ""));

        assertNotNull(restorable);

        JSONObject parsed = (JSONObject) new JSONParser().parse(restorable.getData());

        // both keys are written by encodeRights()/encodeFlags() and the restore
        // step needs them as arrays
        assertTrue(parsed.get("rights") instanceof JSONArray);
        assertTrue(parsed.get("flags") instanceof JSONArray);
    }

    @Test
    public void wrappingNullIsNull() {
        assertNull(RestorableProtection.wrapProtection(null));
    }

    @Test
    public void entityUuidTravelsInsideTheData() throws Exception {
        Protection protection = protection(Protection.Type.PRIVATE, "");
        protection.setEntity("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d");

        RestorableProtection restorable = RestorableProtection.wrapProtection(protection);

        assertNotNull(restorable);

        JSONObject parsed = (JSONObject) new JSONParser().parse(restorable.getData());

        // a frame or a minecart has no block, so the UUID has to survive the file
        // or the restore turns it into a protection of the coordinates instead
        assertEquals("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d", parsed.get("entity"));
    }

    @Test
    public void blockProtectionStoresNoEntity() throws Exception {
        RestorableProtection restorable = RestorableProtection.wrapProtection(protection(Protection.Type.PUBLIC, ""));

        assertNotNull(restorable);

        JSONObject parsed = (JSONObject) new JSONParser().parse(restorable.getData());

        assertNull(parsed.get("entity"));
    }

    @Test
    public void entityTypeSurvivesTheFile() throws Exception {
        File file = File.createTempFile("lwc-backup-entity", ".lwc");
        file.deleteOnExit();

        Protection protection = protection(Protection.Type.PRIVATE, "");
        protection.setEntity("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d");

        Backup writer = new Backup(file, Backup.OperationMode.WRITE, EnumSet.noneOf(BackupManager.Flag.class));
        writer.writeHeader();
        writer.writeRestorable(RestorableProtection.wrapProtection(protection));
        writer.close();

        Backup reader = new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(BackupManager.Flag.class));
        reader.readHeader();
        RestorableProtection restored = (RestorableProtection) reader.readRestorable();
        reader.close();

        assertNotNull(restored);
        assertTrue(restored.getData().contains("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d"));
    }
}
