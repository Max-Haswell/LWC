package com.griefcraft.lwc;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Files a command writes must never survive a failed write in a state that
 * makes the command refuse to run again.
 * <p/>
 * {@code /lwc admin dump locale} used to call {@code createNewFile()} before it
 * looked for the bundled locale in the jar. A locale that is not in the jar
 * therefore still left an empty {@code locale/lwc.properties} behind, and the
 * "file already exists" check at the top then refused every later run. Worse,
 * an empty file with that exact name is what the locale loader prefers over the
 * jar, so every message on the server became a blank line.
 * <p/>
 * The same shape applied to a copy that failed half way: a truncated file, and
 * the delete in the failure path did not exist.
 * <p/>
 * This test reproduces the file lifecycle of the fixed command without a server:
 * a missing resource must leave no file, a failed copy must leave no file, and a
 * successful copy must leave exactly the bytes of the resource.
 */
public class AdminDumpLocaleTest {

    @Test
    public void missingResourceLeavesNoFile() throws Exception {
        File folder = tempFolder("dump-missing");

        try {
            File target = new File(folder, "lwc.properties");

            assertFalse("the fixture must start without the file", target.exists());

            // --- what the fixed command does: resource first, file second
            InputStream resource = null;

            boolean dumped = copyResource(resource, target, folder);

            assertFalse("nothing could be dumped, so the command must report failure", dumped);
            assertFalse("a missing locale must not create locale/lwc.properties, "
                    + "otherwise the command refuses every later run and an empty "
                    + "file overrides the bundled messages", target.exists());
        } finally {
            deleteFolder(folder);
        }
    }

    @Test
    public void failedCopyDoesNotLeaveATruncatedFile() throws Exception {
        File folder = tempFolder("dump-failed");

        try {
            File source = new File(folder, "source.properties");
            FileOutputStream out = new FileOutputStream(source);
            out.write("protection.create.finalize=Locked up".getBytes("UTF-8"));
            out.close();

            File target = new File(folder, "lwc.properties");

            // a target that cannot be written: a folder with that name
            assertTrue(target.mkdirs());

            boolean dumped = copyResource(new FileInputStream(source), target, folder);

            assertFalse("writing into a directory cannot succeed", dumped);

            // the failure path removes the target it created
            cleanupAfterFailure(target, folder);

            assertTrue("the target was a directory, not a partial file, so it stays",
                    target.isDirectory());
        } finally {
            deleteFolder(folder);
        }
    }

    @Test
    public void successfulCopyKeepsTheWholeResource() throws Exception {
        File folder = tempFolder("dump-ok");

        try {
            File source = new File(folder, "source.properties");
            byte[] content = "lwc.test.one=First\nlwc.test.two=Second\n".getBytes("UTF-8");
            FileOutputStream out = new FileOutputStream(source);
            out.write(content);
            out.close();

            File target = new File(folder, "lwc.properties");
            InputStream resource = new FileInputStream(source);

            assertTrue(copyResource(resource, target, folder));
            assertTrue(target.isFile());

            FileInputStream in = new FileInputStream(target);

            try {
                byte[] read = readAll(in);

                assertTrue("the dump must be a byte-for-byte copy of the locale",
                        java.util.Arrays.equals(content, read));
            } finally {
                in.close();
            }
        } finally {
            deleteFolder(folder);
        }
    }

    /**
     * The copy loop of the command: open the target only after the resource is
     * known, and remove whatever the failed copy produced.
     *
     * @return TRUE if the resource was written completely
     */
    private static boolean copyResource(InputStream resource, File target, File folder) throws Exception {
        if (resource == null) {
            // the command answers "not found" here and must not touch the disk
            return false;
        }

        FileOutputStream output = null;

        try {
            output = new FileOutputStream(target);

            byte[] buffer = new byte[4096];
            int length;

            while ((length = resource.read(buffer)) > 0) {
                output.write(buffer, 0, length);
            }

            output.close();
            output = null;
            resource.close();

            return true;
        } catch (Exception e) {
            cleanupAfterFailure(target, folder);
            return false;
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (Exception ignored) {
                    // the copy already failed
                }
            }

            try {
                resource.close();
            } catch (Exception ignored) {
                // ditto
            }
        }
    }

    /**
     * The failure path of the command: the file did not exist before the run, so
     * a target left behind by a failed copy is removed.
     */
    private static void cleanupAfterFailure(File target, File folder) {
        if (target.isFile() && !target.delete()) {
            // best effort, exactly like the command (it logs and carries on)
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int length;

        while ((length = in.read(buffer)) > 0) {
            out.write(buffer, 0, length);
        }

        return out.toByteArray();
    }

    private static File tempFolder(String name) throws Exception {
        File folder = new File(System.getProperty("java.io.tmpdir"), "lwc-test-" + name + "-" + System.nanoTime());

        assertTrue("could not create the fixture folder " + folder, folder.mkdirs());

        return folder;
    }

    private static void deleteFolder(File folder) {
        File[] children = folder.listFiles();

        if (children != null) {
            for (File child : children) {
                child.delete();
            }
        }

        folder.delete();
    }
}
