package com.griefcraft.listeners;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertTrue;

/**
 * The entity-interaction handler refuses to look a protection up when the
 * event carries no block.
 * <p/>
 * {@link org.bukkit.event.entity.EntityInteractEvent#getBlock()} answers null
 * for an interaction that is not with a block, and the handler dereferenced
 * the block straight away - the NPE came out of a plain event instead of
 * leaving the interaction alone. Every other handler in this class and in
 * {@link LWCBlockListener} already treats a null block as "nothing to check".
 */
public class EntityInteractNullBlockTest {

    @Test
    public void entityInteractGuardsANullBlock() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/listeners/LWCEntityListener.java"));

        String body = methodBody(source, "public void entityInteract(");

        assertTrue("entityInteract() must exist - the scan found nothing to check", body != null);

        // the block is read off the event and checked before it is used
        int readBlock = body.indexOf("getBlock()");
        int guard = body.indexOf("if (block == null)");

        assertTrue("entityInteract() must read the block off the event:\n" + body, readBlock > 0);
        assertTrue("entityInteract() must refuse a null block before dereferencing it:\n" + body,
                guard > readBlock);
    }

    /**
     * Extracts the body of a method from its declaration up to the closing brace.
     */
    private static String methodBody(String source, String signature) {
        int start = source.indexOf(signature);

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

            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        return null;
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
        FileInputStream in = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            try {
                in.close();
            } catch (Exception e) {
            }
        }
    }
}
