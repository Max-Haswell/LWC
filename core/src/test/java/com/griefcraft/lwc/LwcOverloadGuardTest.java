package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

import static org.junit.Assert.assertTrue;

/**
 * The four overloads that take "a block" from the outside all have to survive a
 * block they cannot read.
 * <p/>
 * These are the entry points every listener, module and admin command funnels
 * through, and Bukkit answers {@code null} for a block in an unloaded chunk or
 * in a world that was just unloaded. Three of the four were guarded one at a
 * time, in three different passes:
 * <ul>
 * <li>{@code canAccessProtection(Player, Block)} - a null block answered
 * "accessible";</li>
 * <li>{@code resolveProtectionConfiguration(Block, String)} - a null block
 * answered the global default;</li>
 * <li>{@code isProtectable(Block)} - no guard at all, so the admin rebuild loop
 * and the create/worldguard callers threw;</li>
 * <li>{@code canAdminProtection(Player, Block)} and the {@code BlockState}
 * overloads - no guard either, even though they are the same lookup.</li>
 * </ul>
 * A source scan keeps the guards from being dropped again when one overload is
 * touched and its siblings are not.
 */
public class LwcOverloadGuardTest {

    @Test
    public void theBlockOverloadsRefuseWhatTheyCannotRead() throws Exception {
        String source = read();

        assertGuard(source, "public boolean isProtectable(Block block) {",
                "isProtectable(Block) reads the block without a null check");
        assertGuard(source, "public boolean isProtectable(BlockState state) {",
                "isProtectable(BlockState) reads the state without a null check");
        assertGuard(source, "public boolean canAdminProtection(Player player, Block block) {",
                "canAdminProtection(Player, Block) reads the block without a null check");
        assertGuard(source, "public String resolveProtectionConfiguration(BlockState state, String node) {",
                "resolveProtectionConfiguration(BlockState, String) reads the state without a null check");
    }

    @Test
    public void bothIsProtectableOverloadsHonourTheDisabledWorlds() throws Exception {
        String source = read();

        // protections.disabledWorlds is checked in isProtectable(Block); the
        // BlockState overload feeds ProtectionFinder's protectables (the second
        // half of a broken double chest) and answered "protectable" in a world
        // LWC is switched off for
        int start = indexOf(source, "public boolean isProtectable(BlockState state) {");
        String body = source.substring(start, Math.min(source.length(), start + 700));

        assertTrue("isProtectable(BlockState) does not honour protections.disabledWorlds: " + body,
                body.contains("isWorldExcluded("));
    }

    /**
     * The body of a method has to answer before it dereferences its parameter.
     */
    private static void assertGuard(String source, String signature, String message) {
        int start = indexOf(source, signature);
        String body = source.substring(start, Math.min(source.length(), start + 700));

        assertTrue(message + " - the parameter is nullable: " + body, body.contains(" == null"));
    }

    private static int indexOf(String source, String signature) {
        int index = source.indexOf(signature);

        assertTrue(signature + " was not found - the scan would prove nothing", index >= 0);

        return index;
    }

    private static String read() throws Exception {
        File file = null;

        for (String prefix : new String[]{"", ".." + File.separator,
                ".." + File.separator + ".." + File.separator}) {
            File candidate = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "lwc" + File.separator + "LWC.java");

            if (candidate.isFile()) {
                file = candidate;
                break;
            }
        }

        if (file == null) {
            throw new IllegalStateException("LWC.java was not found");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = new FileInputStream(file);

        try {
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

}
