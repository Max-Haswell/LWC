package com.griefcraft.modules.setup;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * The section name /lwc setup limits writes a player's limits under.
 * <p/>
 * {@code LimitsV2.loadLimits()} keys {@code playerLimits} on
 * {@code name.toLowerCase()}, but a new section used to be written with the
 * name exactly as typed. {@code /lwc setup limits Notch stone 5} therefore
 * created {@code players.Notch} next to the {@code players.notch} the plugin
 * reads: the file was saved, the admin was told the limits were set, and the
 * player kept the defaults. The same rule already existed for groups.
 */
public class LimitPlayerSectionTest {

    private static List<String> keys(String... names) {
        return new ArrayList<String>(Arrays.asList(names));
    }

    @Test
    public void anExistingEntryKeepsItsSpelling() {
        // editing an entry that is already there must not create a second one
        assertEquals("Notch", LimitsSetup.resolvePlayerSectionName(keys("Notch", "jeb_"), "notch"));
        assertEquals("jeb_", LimitsSetup.resolvePlayerSectionName(keys("Notch", "jeb_"), "JEB_"));
    }

    @Test
    public void aNewEntryIsWrittenLowerCaseSoItCanBeFound() {
        // the regression: "players.Notch" was written, loadLimits() looked for
        // "players.notch" and the limit never applied
        assertEquals("notch", LimitsSetup.resolvePlayerSectionName(keys("jeb_"), "Notch"));
        assertEquals("notch", LimitsSetup.resolvePlayerSectionName(keys("jeb_"), "NOTCH"));
    }

    @Test
    public void aMissingPlayersSectionStillGivesAnAnswer() {
        // getKeys() answers null for a limitsv2.yml without a players section,
        // and that used to be swallowed as a NullPointerException
        assertEquals("notch", LimitsSetup.resolvePlayerSectionName(null, "Notch"));
        assertEquals("notch", LimitsSetup.resolvePlayerSectionName(Collections.<String>emptyList(), "Notch"));
    }

    @Test
    public void aNullKeyInTheSectionIsSkipped() {
        List<String> section = keys("jeb_");
        section.add(null);

        assertEquals("notch", LimitsSetup.resolvePlayerSectionName(section, "Notch"));
    }

    @Test
    public void aNullNameStaysNull() {
        assertNull(LimitsSetup.resolvePlayerSectionName(keys("notch"), null));
    }
}
