package com.griefcraft.integration.permissions;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The Vault bridge answers the plain SuperPerms group list when Vault cannot
 * be asked - a missing provider, a plugin that throws on the call, anything
 * the optional plugin does to an access check.
 * <p/>
 * {@code VaultPermissions.getGroups()} past versions caught only
 * {@code UnsupportedOperationException} (raised by Vault on SuperPerms
 * bridges). The sibling permission bridges - {@code BukkitPermissions},
 * {@code PEXPermissions} - both catch everything, and the codebase's own
 * contract is "never let an optional plugin lock a player out of their own
 * chest": a plain {@code getPlayerGroups()} failure (NPE, a null provider,
 * a broken Vault registration) escaped the access check as-is and the chest
 * the player owned was simply denied.
 */
public class VaultPermissionsSourceTest {

    @Test
    public void getGroupsAnswersWithTheSafeFallbackForAnyFailure() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/integration/permissions/VaultPermissions.java"));

        String body = methodBody(source, "public List<String> getGroups(Player player)");

        assertTrue("getGroups() must exist - the scan found nothing to check", body != null);

        // no catch (UnsupportedOperationException) or other narrower type
        assertFalse("getGroups() must not catch only UnsupportedOperationException - any other failure would escape the access check:\n" + body,
                body.contains("catch (UnsupportedOperationException"));

        // every failure answer with the plain SuperPerms list
        assertTrue("getGroups() must answer with super.getGroups(player) on failure:\n" + body,
                body.contains("return super.getGroups(player);"));
        assertTrue("getGroups() must catch Throwable:\n" + body,
                body.contains("catch (Throwable e)"));
    }

    @Test
    public void getGroupsGuardsANullProvider() throws Exception {
        String source = read(sourceFile("core/src/main/java/com/griefcraft/integration/permissions/VaultPermissions.java"));

        String body = methodBody(source, "public List<String> getGroups(Player player)");

        assertTrue("getGroups() must exist - the scan found nothing to check", body != null);

        // a Vault registration may hold no provider at all; the call below
        // is then dereferenced unchecked
        assertTrue("getGroups() must refuse a null provider before calling it:\n" + body,
                body.contains("if (perm == null)"));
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
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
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
