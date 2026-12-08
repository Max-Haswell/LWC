package com.griefcraft.modules.admin;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * <code>/lwc admin purgebanned</code> reads <code>banned-players.json</code>
 * since 1.7.10. The reader used to take the part of every line before a
 * <code>|</code> - the format of the old text file - so on any current server it
 * found no name at all and reported "purged" for nobody.
 */
public class PurgeBannedNameTest {

    @Test
    public void aJsonNameIsRead() {
        assertEquals("Notch", AdminPurgeBanned.nameFromJsonLine("    \"name\": \"Notch\","));
    }

    @Test
    public void theLastEntryHasNoTrailingComma() {
        assertEquals("jeb_", AdminPurgeBanned.nameFromJsonLine("\"name\": \"jeb_\""));
    }

    @Test
    public void aJsonNameCanContainSpaces() {
        assertEquals("a b", AdminPurgeBanned.nameFromJsonLine("\"name\": \"a b\" ,"));
    }

    @Test
    public void otherKeysAreIgnored() {
        assertNull(AdminPurgeBanned.nameFromJsonLine("    \"uuid\": \"069a79f4-44e9-4726-a5be-fca90e38aaf5\","));
        assertNull(AdminPurgeBanned.nameFromJsonLine("\"reason\": \"griefing\""));
        assertNull(AdminPurgeBanned.nameFromJsonLine("  {"));
        assertNull(AdminPurgeBanned.nameFromJsonLine(""));
        assertNull(AdminPurgeBanned.nameFromJsonLine(null));
    }

    @Test
    public void anEmptyNameIsNotAName() {
        assertNull(AdminPurgeBanned.nameFromJsonLine("\"name\": \"\""));
    }
}
