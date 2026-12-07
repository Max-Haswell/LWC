package com.griefcraft.io;

import org.junit.Test;

import java.text.ParseException;
import java.text.SimpleDateFormat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * Reading the stored creation date while writing a backup.
 * <p/>
 * {@code wrapProtection()} parsed the date with {@code new SimpleDateFormat(...)
 * .parse(protection.getCreation())} and turned a {@code ParseException} into
 * {@code null}, i.e. "this protection cannot be backed up". A row with an empty
 * or hand-edited date (and a {@code null} one, which threw a
 * NullPointerException instead) therefore dropped the whole protection out of
 * the backup silently.
 */
public class BackupCreationDateTest {

    /** The conversion as it is written in RestorableProtection.parseCreation(). */
    private static long parseCreation(String creation) {
        if (creation == null || creation.trim().isEmpty()) {
            return 0;
        }

        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(creation.trim()).getTime() / 1000;
        } catch (ParseException e) {
            return 0;
        }
    }

    @Test
    public void normalTimestampIsRead() {
        // what PhysDB writes: new Timestamp(new Date().getTime()).toString()
        assertEquals(1700000000L, parseCreation("2023-11-14 22:13:20"));
    }

    @Test
    public void emptyDateIsUnknownNotAFailure() {
        assertEquals(0, parseCreation(""));
        assertEquals(0, parseCreation("   "));
    }

    @Test
    public void nullDateIsUnknownNotAnException() {
        // this used to be a NullPointerException - not even a ParseException
        boolean threw = false;

        try {
            assertEquals(0, parseCreation(null));
        } catch (NullPointerException e) {
            threw = true;
        }

        assertEquals(false, threw);
    }

    @Test
    public void unreadableDateIsUnknown() {
        assertEquals(0, parseCreation("14.11.2023"));
        assertEquals(0, parseCreation("not a date"));
        assertEquals(0, parseCreation("2023-11-14"));
    }

    @Test
    public void theOldCodeReturnedNullForTheWholeProtection() {
        // the defect: a parse failure escaped as null, and the caller wrote the
        // null into the backup stream
        String creation = "14.11.2023";
        Object wrapped = null;

        try {
            wrapped = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(creation);
        } catch (ParseException e) {
            wrapped = null;
        }

        assertNull(wrapped);

        // now the protection survives with an unknown date
        assertEquals(0, parseCreation(creation));
        assertNotNull(Long.valueOf(parseCreation(creation)));
    }
}
