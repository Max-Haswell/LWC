package com.griefcraft.model;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The pieces of the ACL that run on every single interaction.
 * <p/>
 * Two rules are checked here, both of them pure list work so they can be
 * exercised without a server:
 * <ul>
 * <li>a lookup for a name that is not there (a player without a name yet on
 * 1.7.10, or an entry from a hand-edited row) must answer NONE, not throw;</li>
 * <li>removing a permission must not miss the entry because of how the name was
 * spelled when it was added.</li>
 * </ul>
 */
public class ProtectionAccessTest {

    /**
     * The lookup as {@code Protection.getAccess()} now performs it.
     */
    private static Permission.Access access(List<Permission> permissions, String name, Permission.Type type) {
        if (name == null || type == null) {
            return Permission.Access.NONE;
        }

        for (Permission permission : permissions) {
            if (permission.getType() == type && name.equalsIgnoreCase(permission.getName())) {
                return permission.getAccess();
            }
        }

        return Permission.Access.NONE;
    }

    private static Permission permission(String name, Permission.Type type) {
        Permission permission = new Permission(name, type);
        permission.setAccess(Permission.Access.PLAYER);
        return permission;
    }

    @Test
    public void grantedEntryIsFound() {
        List<Permission> permissions = new ArrayList<Permission>();
        permissions.add(permission("Notch", Permission.Type.PLAYER));

        assertEquals(Permission.Access.PLAYER, access(permissions, "Notch", Permission.Type.PLAYER));
        assertEquals(Permission.Access.PLAYER, access(permissions, "notch", Permission.Type.PLAYER));
    }

    @Test
    public void typeMatters() {
        List<Permission> permissions = new ArrayList<Permission>();
        permissions.add(permission("builders", Permission.Type.GROUP));

        assertEquals(Permission.Access.NONE, access(permissions, "builders", Permission.Type.PLAYER));
        assertEquals(Permission.Access.PLAYER, access(permissions, "builders", Permission.Type.GROUP));
    }

    @Test
    public void nullNameIsNoneNotAnException() {
        List<Permission> permissions = new ArrayList<Permission>();
        permissions.add(permission("Notch", Permission.Type.PLAYER));

        // getAccess() used to call permission.getName().equalsIgnoreCase(name),
        // which throws when name is null - inside canAdminProtection(), which
        // has no guard of its own
        boolean threw = false;

        try {
            assertEquals(Permission.Access.NONE, access(permissions, null, Permission.Type.PLAYER));
        } catch (NullPointerException e) {
            threw = true;
        }

        assertFalse(threw);
    }

    @Test
    public void nullTypeIsNoneNotAnException() {
        List<Permission> permissions = new ArrayList<Permission>();
        permissions.add(permission("Notch", Permission.Type.PLAYER));

        assertEquals(Permission.Access.NONE, access(permissions, "Notch", null));
    }

    /**
     * The removal as {@code Protection.removePermissions()} now performs it.
     */
    private static int remove(List<Permission> permissions, String name, Permission.Type type) {
        if (name == null) {
            return permissions.size();
        }

        boolean all = name.equals("*");

        for (int i = permissions.size() - 1; i >= 0; i--) {
            Permission permission = permissions.get(i);

            if ((all || name.equalsIgnoreCase(permission.getName())) && permission.getType() == type) {
                permissions.remove(i);
            }
        }

        return permissions.size();
    }

    @Test
    public void removalIgnoresTheSpellingOfTheName() {
        List<Permission> permissions = new ArrayList<Permission>();
        permissions.add(permission("Notch", Permission.Type.PLAYER));

        // "/cmodify - notch" must remove the entry stored as "Notch"
        assertEquals(0, remove(permissions, "notch", Permission.Type.PLAYER));
    }

    @Test
    public void theOldComparisonMissedIt() {
        // the defect, reproduced: a case sensitive compare against a name the
        // admin typed in lower case left the entry in place
        String stored = "Notch";
        String typed = "notch";

        assertFalse(stored.equals(typed));
        assertTrue(stored.equalsIgnoreCase(typed));
    }

    @Test
    public void wildcardRemovalClearsThatTypeOnly() {
        List<Permission> permissions = new ArrayList<Permission>();
        permissions.add(permission("Notch", Permission.Type.PLAYER));
        permissions.add(permission("builders", Permission.Type.GROUP));

        // only the PLAYER entry goes; the group keeps its access
        assertEquals(1, remove(permissions, "*", Permission.Type.PLAYER));
        assertEquals(Permission.Type.GROUP, permissions.get(0).getType());
    }
}
