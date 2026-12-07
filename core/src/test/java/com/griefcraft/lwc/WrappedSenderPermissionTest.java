package com.griefcraft.lwc;

import org.junit.Test;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;

/**
 * The permission helpers must not treat the {@code LWCPlayer} wrapper as the
 * console.
 * <p/>
 * {@code LWCPlayer} implements {@link org.bukkit.command.CommandSender} (so a
 * locale can be sent to it) but not {@link org.bukkit.entity.Player}. Every
 * permission helper in LWC starts with "not a player => allowed", which is how
 * the console is handled. The modules hand it the wrapper all the same
 * ({@code lwc.isAdmin(player)} where {@code player} is the LWCPlayer), so
 * <em>every</em> check answered true for a normal player:
 * <ul>
 *   <li>{@code /lwc flag magnet on} - the restricted-flag test passed, so any
 *       player could switch restricted flags on;</li>
 *   <li>{@code /lwc -r} on somebody else's chest - hasAdminPermission() passed
 *       and the protection was removed.</li>
 * </ul>
 * {@link LWC#getBukkitPlayer(CommandSender)} is the single place that unwraps
 * it; these tests keep it honest without a server.
 */
public class WrappedSenderPermissionTest {

    private static Method method(String name, Class<?>... parameterTypes) throws Exception {
        return LWC.class.getMethod(name, parameterTypes);
    }

    @Test
    public void theUnwrapperAnswersAPlayer() throws Exception {
        // a sender that is neither a Player nor an LWCPlayer is "console" and
        // has to stay that way, so the unwrapper answers the real Player type
        // (and null for anything else)
        Method getBukkitPlayer = method("getBukkitPlayer", org.bukkit.command.CommandSender.class);

        assertEquals(org.bukkit.entity.Player.class, getBukkitPlayer.getReturnType());
    }

    @Test
    public void permissionHelpersAcceptACommandSender() throws Exception {
        // isAdmin(CommandSender) and hasPermission(CommandSender, ...) are the
        // two that were fooled; both still have to exist for the console path
        assertEquals(boolean.class, method("isAdmin", org.bukkit.command.CommandSender.class).getReturnType());
        assertEquals(boolean.class, method("hasPermission", org.bukkit.command.CommandSender.class, String.class, String[].class).getReturnType());
        assertEquals(boolean.class, method("hasAdminPermission", org.bukkit.command.CommandSender.class, String.class).getReturnType());
    }

    @Test
    public void thePlayerOverloadsStillExist() throws Exception {
        assertEquals(boolean.class, method("isAdmin", org.bukkit.entity.Player.class).getReturnType());
        assertEquals(boolean.class, method("isMod", org.bukkit.entity.Player.class).getReturnType());
    }

    @Test
    public void permissionChecksUseTheUnwrapper() throws Exception {
        // isAdmin(CommandSender) and hasPermission(CommandSender, ...) must both
        // go through getBukkitPlayer(); the wrapper is not a Player, so without
        // it both answered true for every wrapped sender
        String source = readLwcSource();

        int isAdmin = source.indexOf("public boolean isAdmin(CommandSender sender)");
        int hasPermission = source.indexOf("public boolean hasPermission(CommandSender sender, String node, String... fallback)");
        int unwrap = source.indexOf("public Player getBukkitPlayer(CommandSender sender)");

        assertEquals(true, unwrap > 0);
        assertEquals(true, isAdmin > unwrap);
        assertEquals(true, hasPermission > isAdmin);

        String isAdminBody = source.substring(isAdmin, hasPermission);
        String hasPermissionBody = source.substring(hasPermission, source.indexOf("private boolean isPermissionExplicitlySet"));

        assertEquals(true, isAdminBody.contains("getBukkitPlayer(sender)"));
        assertEquals(true, hasPermissionBody.contains("getBukkitPlayer(sender)"));
    }

    private static String readLwcSource() throws Exception {
        java.io.File file = new java.io.File("src/main/java/com/griefcraft/lwc/LWC.java");

        if (!file.exists()) {
            // running from the repository root instead of core/
            file = new java.io.File("core/src/main/java/com/griefcraft/lwc/LWC.java");
        }

        java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(file), "UTF-8"));
        StringBuilder source = new StringBuilder();
        String line;

        while ((line = reader.readLine()) != null) {
            source.append(line).append('\n');
        }

        reader.close();
        return source.toString();
    }
}
