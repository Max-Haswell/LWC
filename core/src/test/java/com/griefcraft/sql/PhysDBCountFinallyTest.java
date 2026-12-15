package com.griefcraft.sql;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertTrue;

/**
 * The COUNT(*) readers in {@link PhysDB} close their {@code ResultSet} in a
 * {@code finally}, not only on the happy path.
 * <p/>
 * {@code count = set.getInt("count")} reads the row; if the driver throws while
 * reading it, the set is never closed and the connection leaks - on MySQL that
 * leaves the connection's result set open until the GC runs, and the next
 * statement on the connection is refused. {@code fetch()} hands back
 * {@code set.getObject(column)} and used to close only on the success path
 * too.
 * <p/>
 * A source scan: every method that opens a {@code ResultSet} in this file must
 * close it from inside a {@code finally}.
 */
public class PhysDBCountFinallyTest {

    @Test
    public void openingMethodsCloseResultSetsInFinally() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/sql/PhysDB.java"));

        for (String method : new String[]{"private Object fetch(", "public int getProtectionCount(String player)", "public int getHistoryCount(String player)", "public int getProtectionCount(String player, int blockId)"}) {
            String body = methodBody(source, method);

            assertTrue(method + " must exist in PhysDB - the scan found nothing to check", body != null);
            assertTrue(method + " closes the ResultSet only on the happy path:\n" + body,
                    body.contains("finally") && body.contains("close()"));
        }

        // the happy-path closes are gone: a set must never be closed outside a
        // finally, otherwise an exception between open and close leaks it
        String fetch = methodBody(source, "private Object fetch(");
        assertTrue("fetch() still closes the set inside its success path (duplicate close):\n" + fetch,
                !fetch.contains("return set.getObject(column);\n            }\n\n            set.close();"));
    }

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
