package com.griefcraft.modules;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A registration must survive a wrapper without a UUID.
 * <p/>
 * The owner column holds a UUID for everything written by a current build, and
 * every registration path called {@code player.getUniqueId().toString()} on the
 * way in. {@code LWCPlayer#getUniqueId()} answers <b>null</b> for a wrapper whose
 * Player is gone, so the {@code toString()} threw a NullPointerException out of
 * the middle of a registration: the block was left unlocked and the player was
 * not told why. {@code PhysDB#registerProtection} (and its entity counterpart)
 * resolve a name through {@code UUIDRegistry.toStorageKey()} themselves, so the
 * name is a valid fallback.
 * <p/>
 * Only CreateModule is affected: it holds an {@code LWCPlayer}, whose
 * {@code getUniqueId()} answers null when the Player behind the wrapper is gone.
 * The other registration paths (the block listener, EntityModule) have a real
 * {@code Player}, where the UUID is never null, and were checked but left alone.
 * <p/>
 * This is a source scan.
 */
public class RegistrationOwnerKeyTest {

    @Test
    public void createModuleResolvesTheOwnerKey() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/create/CreateModule.java"));

        assertTrue("CreateModule does not resolve an owner key:\n" + source,
                source.contains("player.getUniqueId() != null ? player.getUniqueId().toString() : player.getName()"));
        assertFalse("CreateModule still calls getUniqueId().toString() unguarded",
                source.contains("player.getUniqueId().toString(),"));
        assertTrue("the resolved key is not used for the registrations",
                countOccurrences(source, "ownerKey, \"\", blockX") + countOccurrences(source, "ownerKey, password, blockX") >= 3);
    }

    @Test
    public void theArmedModifyActionIsClearedOnEveryExit() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/modify/ModifyModule.java"));

        String handler = methodBody(source, "public void onProtectionInteract(LWCProtectionInteractEvent event)");

        assertTrue("onProtectionInteract() must exist", handler != null);

        // every "return" between the access check and the rights change has to
        // clear the action first, otherwise the next click anywhere is consumed
        // as another rights change
        String accessDenied = "protection.accessdenied\");";

        int denied = handler.indexOf(accessDenied);

        assertTrue("the access check is gone:\n" + handler, denied > 0);
        assertTrue("the access-denied exit does not clear the armed action:\n" + handler,
                handler.indexOf("removeModes(", denied) > denied
                        && handler.indexOf("removeModes(", denied) - denied < 600);
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int index = haystack.indexOf(needle);

        while (index >= 0) {
            count++;
            index = haystack.indexOf(needle, index + 1);
        }

        return count;
    }

    private static File sourceFile(String path) {
        String separator = File.separator;

        for (String prefix : new String[]{"", ".." + separator, ".." + separator + ".." + separator}) {
            File file = new File(prefix + path.replace("/", separator));

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException(path + " was not found from " + new File("").getAbsolutePath());
    }

    private static String read(File file) throws Exception {
        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }
}
