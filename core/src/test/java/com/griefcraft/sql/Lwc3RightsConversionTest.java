package com.griefcraft.sql;

import com.griefcraft.model.Permission;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Converting an LWC3 {@code rights} row to an LWC4 access level.
 * <p/>
 * The two numbering schemes differ and the columns used to be copied over as if
 * they were the same: 3.x stored -1 / 0 / 1 for no access / player / admin (see
 * {@code AccessRight} in the 3.x sources), while the 4.x {@code Access} enum is
 * 0 / 1 / 2. Reading the old value as the new ordinal therefore demoted every
 * converted right by one level - a player's chest stopped opening for them,
 * which is exactly the "converted rights from LWC 3 were not able to access
 * protections" report - and the -1 of a revoked row left the enum range, where
 * the range check answers PLAYER, i.e. a denial turned into a grant.
 */
public class Lwc3RightsConversionTest {

    @Test
    public void playerRightsSurviveTheConversion() {
        // the defect: this came out as NONE and the chest stopped opening for
        // the very player the right was written for
        assertEquals(Permission.Access.PLAYER, PhysDB.accessFromLwc3(0));
    }

    @Test
    public void adminRightsStayAdmin() {
        // the defect: this came out as PLAYER
        assertEquals(Permission.Access.ADMIN, PhysDB.accessFromLwc3(1));
    }

    @Test
    public void aRevokedRowIsNotAGrant() {
        // the defect: -1 fell out of the range check and became PLAYER
        assertNull(PhysDB.accessFromLwc3(-1));
    }

    @Test
    public void theConverterUsesTheMapping() throws Exception {
        // the mapping above is only worth anything if the migration step calls
        // it: the old line read the 3.x column as the 4.x ordinal directly
        java.io.File file = new java.io.File("core/src/main/java/com/griefcraft/sql/PhysDB.java");

        if (!file.isFile()) {
            file = new java.io.File("../core/src/main/java/com/griefcraft/sql/PhysDB.java");
        }

        assertTrue("PhysDB.java was not found", file.isFile());

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        java.io.FileInputStream stream = new java.io.FileInputStream(file);

        try {
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }
        } finally {
            stream.close();
        }

        String source = new String(out.toByteArray(), "UTF-8");

        assertFalse("the 4.0 conversion still reads the 3.x rights column as a 4.x ordinal",
                source.contains("Permission.accessAt(set.getInt(\"rights\"))"));
        assertTrue("the 4.0 conversion does not use accessFromLwc3()",
                source.contains("accessFromLwc3(set.getInt(\"rights\"))"));
    }

    @Test
    public void anUnknownValueIsDropped() {
        // neither build writes these; the range-checked lookup would have
        // answered PLAYER for both
        assertNull(PhysDB.accessFromLwc3(2));
        assertNull(PhysDB.accessFromLwc3(99));
    }
}
