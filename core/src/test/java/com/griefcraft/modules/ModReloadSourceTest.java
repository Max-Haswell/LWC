package com.griefcraft.modules;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Settings that are copied into a field have to be re-read on
 * <code>/lwc admin reload</code>.
 * <p/>
 * <b>MagnetModule</b> read <code>magnet.enabled</code>, the radius, the item
 * blacklist and <code>perSweep</code> exactly once, in <code>load()</code>, and
 * scheduled its repeating sweep there as well. A reload therefore neither
 * applied a changed radius nor could switch the magnet on: with
 * <code>magnet.enabled: false</code> at startup no task was ever created, and
 * enabling it needed a full server restart. The reload path now re-reads the
 * file and restarts the schedule instead of stacking a second one on top.
 * <p/>
 * <b>DoorsModule</b> reads <code>doors.enabled</code>, <code>doors.interval</code>
 * and <code>doors.doubleDoors</code> on every click, but <code>doors.action</code>
 * only in <code>load()</code>.
 */
public class ModReloadSourceTest {

    @Test
    public void magnetModuleReactsToReload() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/flag/MagnetModule.java"));

        String reload = methodBody(source, "public void onReload(LWCReloadEvent event)");

        assertTrue("MagnetModule has no onReload(): a changed magnet.yml is never applied, and "
                + "magnet.enabled cannot be switched on without a restart", reload != null);

        assertTrue("onReload() does not re-read the configuration:\n" + reload,
                reload.contains("readConfiguration()"));

        assertTrue("onReload() does not (re)start the sweep:\n" + reload, reload.contains("start()"));

        // starting twice would run two sweeps over the same queue
        String start = methodBody(source, "private void start()");

        assertTrue("start() must exist - the scan found nothing to check", start != null);
        assertTrue("start() does not cancel the previous task, so a reload stacks a second sweep:\n" + start,
                start.contains("cancelTask("));

        String load = methodBody(source, "public void load(LWC lwc)");

        assertFalse("load() copies the settings itself again instead of using readConfiguration():\n" + load,
                load.contains("configuration.getBoolean("));
    }

    @Test
    public void doorsModuleReReadsTheAction() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/doors/DoorsModule.java"));

        String reload = methodBody(source, "public void onReload(LWCReloadEvent event)");

        assertTrue("DoorsModule has no onReload(): doors.action stays at whatever it was when the "
                + "server started", reload != null);
        assertTrue("onReload() does not re-read doors.action:\n" + reload, reload.contains("loadAction()"));
    }

    @Test
    public void theMagnetSweepDoesNotRemoveAndRedropOnAMissingBlock() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/flag/MagnetModule.java"));

        String run = methodBody(source, "public void run()");

        assertTrue("the sweep body must exist - the scan found nothing to check", run != null);

        int guard = run.indexOf("block == null");

        assertTrue("the sweep no longer guards against a magnet block in an unloaded world:\n" + run, guard > 0);

        int remove = run.indexOf("item.remove()");

        assertTrue("the item is removed before the block is checked:\n" + run, remove > guard);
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
