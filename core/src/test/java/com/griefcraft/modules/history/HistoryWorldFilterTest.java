package com.griefcraft.modules.history;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The history tool is looked up by coordinates only, because the history table
 * has no world column.
 * <p/>
 * Clicking an unprotected block in one world therefore listed the transactions of
 * a protection that sits at the same x/y/z in a <b>different</b> world, and the
 * ownership check below it then answered "not yours" for the player who was
 * standing right in front of the block. The rows carry the protection id, and a
 * protection that still exists knows its world, so the loaded list is filtered
 * against it - rows whose protection is already gone are kept, since those are
 * exactly the ones the tool exists to show.
 */
public class HistoryWorldFilterTest {

    @Test
    public void theToolAsksForTheClickedWorld() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/history/HistoryModule.java"));

        String blockInteract = methodBody(source, "public void onBlockInteract(LWCBlockInteractEvent event)");
        String protectionInteract = methodBody(source, "public void onProtectionInteract(LWCProtectionInteractEvent event)");

        assertTrue(blockInteract != null && protectionInteract != null);

        assertTrue("the block path does not pass the clicked world:\n" + blockInteract,
                blockInteract.contains("getWorld()"));
        assertTrue("the protection path does not pass the protection's world:\n" + protectionInteract,
                protectionInteract.contains("getWorld()"));

        // the world is a parameter, so it is part of the declaration and not of
        // the body: assert on the declaration, then on what the body does with it
        assertTrue("historyTool() does not take the world",
                source.contains("private void historyTool(LWC lwc, Player player, String world,"));

        String tool = methodBody(source, "private void historyTool(");

        assertTrue("historyTool() must exist", tool != null);
        assertTrue("historyTool() does not filter the loaded rows:\n" + tool, tool.contains("filterByWorld("));
    }

    @Test
    public void aRowFromAnotherWorldIsDropped() {
        // the filter is a pure function of the row's protection world, so it can
        // be checked without a server: build three rows, only one of which has a
        // protection in the clicked world
        com.griefcraft.model.History mine = new com.griefcraft.model.History();
        mine.setProtection(protection("world"));
        com.griefcraft.model.History elsewhere = new com.griefcraft.model.History();
        elsewhere.setProtection(protection("world_nether"));
        com.griefcraft.model.History gone = new com.griefcraft.model.History();

        java.util.List<com.griefcraft.model.History> rows =
                new java.util.ArrayList<com.griefcraft.model.History>();
        rows.add(mine);
        rows.add(elsewhere);
        rows.add(gone);

        java.util.List<com.griefcraft.model.History> filtered =
                HistoryModule.filterByWorld(null, rows, "world");

        assertTrue("the row of this world was dropped", filtered.contains(mine));
        assertFalse("a row of another world was kept", filtered.contains(elsewhere));
        assertTrue("a row whose protection is already gone was dropped", filtered.contains(gone));
    }

    private static com.griefcraft.model.Protection protection(String world) {
        com.griefcraft.model.Protection protection = new com.griefcraft.model.Protection();
        protection.setWorld(world);

        return protection;
    }

    @Test
    public void aRowWithNoProtectionIsKept() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/history/HistoryModule.java"));

        String filter = methodBody(source, "static List<History> filterByWorld(");

        assertTrue("filterByWorld() must exist", filter != null);
        assertTrue("a removed protection has no world to compare against and must not be dropped:\n" + filter,
                filter.contains("protection == null"));
    }

    private static String methodBody(String source, String declaration) {
        int start = source.indexOf(declaration);

        if (start < 0) {
            return null;
        }

        int open = source.indexOf('{', start);
        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        return source.substring(open);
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
