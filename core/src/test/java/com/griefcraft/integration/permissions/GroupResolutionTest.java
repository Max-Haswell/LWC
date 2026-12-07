package com.griefcraft.integration.permissions;

import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachmentInfo;

import org.junit.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;

/**
 * Which groups a player is considered to be in.
 * <p/>
 * The group list is what makes {@code /cmodify g:Builder} and the
 * {@code groups.<name>.*} limits work, and it is read on every access check.
 * Three things in the old implementation were wrong:
 * <ul>
 *   <li>the nodes a player has <b>denied</b> are part of
 *       getEffectivePermissions() with value=false, and they were added as
 *       memberships - a player removed from a group kept access through it;</li>
 *   <li>a nested node such as {@code group.admin.rank.5} produced a "group"
 *       named "admin.rank.5", which no AC entry or limit can ever match;</li>
 *   <li>duplicates were not removed, while every consumer treats the result as
 *       a set of groups.</li>
 * </ul>
 * The test drives the real method through a proxy Player, so it covers the
 * filtering itself instead of a copy of it.
 */
public class GroupResolutionTest {

    /**
     * The player's nodes. The Bukkit class refuses a null permissible and the
     * nodes are what the proxy has to answer with, so the two reference each
     * other through this holder.
     */
    private static final class Holder {
        private Set<PermissionAttachmentInfo> nodes = new LinkedHashSet<PermissionAttachmentInfo>();
        private Player player;
    }

    private static PermissionAttachmentInfo node(Holder holder, String permission, boolean value) {
        return new PermissionAttachmentInfo(holder.player, permission, null, value);
    }

    /** A player whose effective nodes and hasPermission() answers are given. */
    private static Player player(final String prefix, final Holder holder) {
        Player proxy = (Player) Proxy.newProxyInstance(GroupResolutionTest.class.getClassLoader(),
                new Class<?>[]{Player.class}, new InvocationHandler() {
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if (method.getName().equals("getEffectivePermissions")) {
                            return holder.nodes;
                        }

                        if (method.getName().equals("hasPermission")) {
                            String wanted = (String) args[0];

                            // a negated node wins over an inherited one
                            for (PermissionAttachmentInfo info : holder.nodes) {
                                if (info.getPermission().equals(wanted)) {
                                    return info.getValue();
                                }
                            }

                            return wanted.startsWith(prefix);
                        }

                        if (method.getName().equals("getName")) {
                            return "Builder";
                        }

                        return null;
                    }
                });

        holder.player = proxy;

        return proxy;
    }

    /** @param permissions the nodes, as permission -> granted */
    private static List<String> groups(String... permissions) {
        Holder holder = new Holder();
        Player player = player("group.", holder);

        for (int i = 0; i < permissions.length; i++) {
            String entry = permissions[i];
            boolean granted = true;

            if (entry.startsWith("!")) {
                entry = entry.substring(1);
                granted = false;
            }

            holder.nodes.add(node(holder, entry, granted));
        }

        return new SuperPermsPermissions().getGroups(player);
    }

    @Test
    public void plainGroupNodesAreFound() {
        assertEquals(new HashSet<String>(Arrays.asList("Builder", "Admin")),
                new HashSet<String>(groups("group.Builder", "group.Admin", "lwc.protect")));
    }

    @Test
    public void deniedGroupIsNotAMembership() {
        // how a permission plugin removes someone from a group they inherited
        assertEquals(0, groups("!group.Builder").size());
    }

    @Test
    public void nestedNodesAreNotGroups() {
        assertEquals(0, groups("group.Builder.rank.5", "group.*", "group.").size());
    }

    @Test
    public void duplicateMembershipsCollapse() {
        // same group, two spellings: one membership
        assertEquals(1, groups("group.Builder", "group.builder").size());
    }

    @Test
    public void nullPlayerIsEmptyNotAnException() {
        assertEquals(0, new SuperPermsPermissions().getGroups(null).size());
    }
}
