package com.griefcraft.model;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A confirmation callback must not escape as an internal error.
 * <p/>
 * {@code /lwc confirm} removes the action <b>before</b> it runs the callback (so
 * a destructive command cannot be repeated by pressing the same chat history
 * line again), and then calls {@code ConfirmAction#onConfirm()}. Anything the
 * callback throws therefore climbed out of the command handler: the player was
 * told nothing, and there was no second chance either, because the action that
 * held the callback was already gone.
 */
public class ConfirmActionGuardTest {

    @Test
    public void theCallbackIsGuarded() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/model/ConfirmAction.java"));

        String onConfirm = methodBody(source, "public void onConfirm()");

        assertTrue("onConfirm() must exist", onConfirm != null);
        assertTrue("the callback is not wrapped in a try:\n" + onConfirm, onConfirm.contains("try {"));
        assertTrue("a failing callback is not reported:\n" + onConfirm,
                onConfirm.contains("reportInternalError("));

        // and the null callback has to stay harmless
        assertTrue("a ConfirmAction without a callback is not handled:\n" + onConfirm,
                onConfirm.contains("callback == null"));
    }

    @Test
    public void theActionIsRemovedBeforeTheCallbackRuns() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/modules/confirm/ConfirmModule.java"));

        String handler = methodBody(source, "public void onCommand(LWCCommandEvent event)");

        assertTrue(handler != null);

        int remove = handler.indexOf("removeAction(");
        int run = handler.indexOf("onConfirm()");

        assertTrue("the confirmation is not consumed before it runs, so it can be replayed:\n" + handler,
                remove > 0 && run > remove);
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
