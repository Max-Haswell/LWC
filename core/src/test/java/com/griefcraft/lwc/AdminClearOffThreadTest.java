package com.griefcraft.lwc;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@code /lwc admin clear} must not touch the database on the server thread.
 * <p/>
 * Both branches of the command work on the whole protections table:
 * <ul>
 * <li>{@code clear protections} - one UPDATE plus one DELETE over every
 * row;</li>
 * <li>{@code clear rights} - a full scan plus an UPDATE per protection.</li>
 * </ul>
 * They used to run inside the command handler, i.e. in the tick that delivered
 * the chat line: on a populated server the clear froze every tick for seconds
 * and ran past the watchdog timeout, which kills the server. {@code clear
 * rights} was even worse: it built a {@code Protection} object per row through
 * {@code loadProtections()} first.
 * <p/>
 * This test is a source scan. It fails if either branch goes back to calling
 * the database directly from the handler instead of from an asynchronous task.
 */
public class AdminClearOffThreadTest {

    @Test
    public void theClearCommandRunsInAnAsyncTask() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/admin/AdminClear.java"));

        String handler = methodBody(source, "public void onCommand(LWCCommandEvent event)");

        assertTrue("onCommand() must exist - the scan found nothing to check", handler != null);

        int protectionsTask = handler.indexOf("scheduleAsyncDelayedTask");

        assertTrue("the clear command no longer schedules its work, so it runs inside the tick again:\n"
                + handler, protectionsTask > 0);

        // the delete itself has to sit inside that task, i.e. after the call
        int clearProtections = handler.indexOf("removeAllProtections()");

        assertTrue("removeAllProtections() is not reached at all any more", clearProtections > 0);
        assertTrue("removeAllProtections() runs before the async task is scheduled, i.e. on the server thread:\n"
                + handler, clearProtections > protectionsTask);

        int clearRights = handler.indexOf("clearAllRights()");

        assertTrue("clearAllRights() is not reached at all any more", clearRights > 0);
        assertTrue("clearAllRights() runs before the async task is scheduled, i.e. on the server thread:\n"
                + handler, clearRights > protectionsTask);

        // the old implementation read the whole table into Protection objects on
        // the server thread; that must not come back
        assertFalse("the rights branch reads every protection with loadProtections() again, which builds "
                        + "one Protection object per row inside the tick:\n" + handler,
                handler.contains("loadProtections("));

        // the task answers the admin, and it is not the server thread: the
        // message has to hop back, or it is written while the locale parser and
        // the event system are in use by the tick (and after the player left)
        assertFalse("the asynchronous clear task sends its answer directly, from its own thread:\n" + handler,
                handler.contains("answerTo.sendMessage("));

        assertTrue("the clear command answers with no locale message at all any more:\n" + handler,
                handler.contains("sendLocaleLater("));
    }

    @Test
    public void theRightsPageWalkerDoesNotStreamWhileItWrites() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/sql/PhysDB.java"));

        String walker = methodBody(source, "private int collectRightsPage(");

        assertTrue("collectRightsPage() must exist - the scan found nothing to check", walker != null);

        // MySQL/MariaDB refuse a second query on a connection that is still
        // walking a result set, and SQLite keeps the table locked under it: the
        // page has to be bounded, and the write must not happen inside it
        assertTrue("collectRightsPage() no longer bounds the page, so it would hold the read cursor open "
                        + "over the whole table:\n" + walker,
                walker.contains("LIMIT ?"));

        assertFalse("collectRightsPage() writes while its own result set is open:\n" + walker,
                walker.contains("executeUpdate("));

        String clear = methodBody(source, "public int clearAllRights()");

        assertTrue("clearAllRights() must exist - the scan found nothing to check", clear != null);

        assertTrue("clearAllRights() no longer writes the rows it collected:\n" + clear,
                clear.contains("flushRights("));

        // "id > ?" paging, not LIMIT/OFFSET: rows are written in between, and an
        // OFFSET skips or repeats rows when the set changes underneath
        assertTrue("clearAllRights() no longer pages by id:\n" + walker,
                walker.contains("id > ?"));
    }

    /**
     * Extracts the body of a method from its declaration up to the closing brace
     * of the method, using brace counting. Returns null when the declaration is
     * not in the source.
     */
    private static String methodBody(String source, String declaration) {
        int start = source.indexOf(declaration);

        if (start < 0) {
            return null;
        }

        int open = source.indexOf('{', start);

        if (open < 0) {
            return null;
        }

        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            // crude but enough: the sources this runs on contain no braces inside
            // string literals of the methods under test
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

        throw new IllegalStateException(path + " was not found from " + new File("").getAbsolutePath()
                + " - the scan would prove nothing");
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

    @Test
    public void theBraceScannerFindsTheRightBody() {
        // if this stops working the checks above pass for the wrong reason
        String body = methodBody("void a() { int x = 1; } void b() { }", "void a()");

        assertTrue(body != null && body.contains("int x = 1"));
        assertFalse(body.contains("void b()"));
    }
}
