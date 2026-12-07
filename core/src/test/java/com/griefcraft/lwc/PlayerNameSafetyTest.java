package com.griefcraft.lwc;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Player names that go into the purge SQL.
 * <p/>
 * {@code fastRemoveProtectionsByPlayer()} builds its WHERE clause by string
 * concatenation. {@code /lwc admin purge} filtered out quotes itself, but
 * {@code /lwc admin purgebanned} feeds names straight from
 * {@code banned-players.txt} and did not - so a quote in that file ended the
 * string literal and the rest of the line became SQL.
 */
public class PlayerNameSafetyTest {

    @Test
    public void ordinaryNamesAreAccepted() {
        assertTrue(LWC.isSafePlayerName("Notch"));
        assertTrue(LWC.isSafePlayerName("a_b-c.d"));
        assertTrue(LWC.isSafePlayerName("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d"));
        // spaces are trimmed in the ban list, but a name with one is not SQL
        assertTrue(LWC.isSafePlayerName("some name"));
    }

    @Test
    public void quotesAreRejected() {
        assertFalse(LWC.isSafePlayerName("O'Brien"));
        assertFalse(LWC.isSafePlayerName("' OR '1'='1"));
        assertFalse(LWC.isSafePlayerName("x'; DROP TABLE lwc_protections; --"));
        assertFalse(LWC.isSafePlayerName("\" OR 1=1 --"));
    }

    @Test
    public void controlCharactersAndBackslashesAreRejected() {
        assertFalse(LWC.isSafePlayerName("bad\\name"));
        assertFalse(LWC.isSafePlayerName("name\nwith newline"));
        assertFalse(LWC.isSafePlayerName("name\rwith carriage return"));
        assertFalse(LWC.isSafePlayerName("name\0with null"));
        assertFalse(LWC.isSafePlayerName("name; DROP TABLE x"));
    }

    @Test
    public void emptyAndNullAreRejected() {
        assertFalse(LWC.isSafePlayerName(null));
        assertFalse(LWC.isSafePlayerName(""));
        assertFalse(LWC.isSafePlayerName("   "));
    }
}
