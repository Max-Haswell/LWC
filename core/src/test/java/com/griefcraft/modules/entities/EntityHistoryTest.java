package com.griefcraft.modules.entities;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * One entity protection, one transaction in the history.
 * <p/>
 * {@code registerEntityProtection()} writes the transaction itself, right after
 * the INSERT - the same way {@code registerProtection()} does for a block.
 * {@code EntityModule} wrote a second one on top of that, so every
 * <code>/centity</code> produced two ACTIVE transactions for the same frame:
 * <code>/lwc history</code> listed it twice and the economy module counted its
 * price twice when it summed up a player's paid protections.
 * <p/>
 * The source scan is what can be checked without a server: the behaviour itself
 * needs Bukkit.
 */
public class EntityHistoryTest {

    @Test
    public void theModuleDoesNotWriteASecondTransaction() throws Exception {
        String source = read(sourceFile("EntityModule.java"));

        assertTrue("EntityModule.java was not found - the scan proves nothing", source != null);
        assertTrue("the entity protection is not registered through the database any more",
                source.contains("registerEntityProtection("));
        assertEquals("EntityModule writes the history transaction itself again - "
                        + "registerEntityProtection() already does that, so the frame shows up twice",
                0, occurrences(source, "createHistoryObject()"));
    }

    @Test
    public void theDatabaseWritesExactlyOneTransaction() throws Exception {
        String source = read(sourceFile("PhysDB.java"));
        int start = source.indexOf("public Protection registerEntityProtection(");

        assertTrue("registerEntityProtection() was not found", start >= 0);

        String body = source.substring(start, source.indexOf("\n    /**", start));

        assertEquals("registerEntityProtection() has to write the transaction for the new row",
                1, occurrences(body, "createHistoryObject()"));
    }

    private static int occurrences(String haystack, String needle) {
        int count = 0;
        int index = haystack.indexOf(needle);

        while (index >= 0) {
            count++;
            index = haystack.indexOf(needle, index + needle.length());
        }

        return count;
    }

    private static File sourceFile(String name) {
        String[] roots = {"core/src/main/java/com/griefcraft/", "src/main/java/com/griefcraft/"};

        for (String root : roots) {
            File direct = new File(root + "modules/entities/" + name);
            File sql = new File(root + "sql/" + name);

            if (direct.exists()) {
                return direct;
            }

            if (sql.exists()) {
                return sql;
            }
        }

        return new File("core/src/main/java/com/griefcraft/sql/" + name);
    }

    private static String read(File file) throws Exception {
        FileInputStream input = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int length;

            while ((length = input.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            input.close();
        }
    }
}
