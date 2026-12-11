package com.griefcraft.modules.pluginsupport;

import com.griefcraft.model.Permission;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

/**
 * A TOWN access entry may only raise the access level, never lower it.
 * <p/>
 * {@code Towny#onAccessRequest} walked the protection's permissions - a
 * {@code HashSet}, i.e. no fixed order - and wrote the answer of every single
 * entry straight into the event:
 *
 * <pre>
 * for (Permission permission : protection.getPermissions()) {
 *     if (!town.hasResident(player.getName())) {
 *         event.setAccess(Permission.Access.NONE);   // revokes what an earlier town granted
 *     } else {
 *         event.setAccess(Permission.Access.PLAYER);
 *     }
 * }
 * </pre>
 *
 * A protection named in several towns ({@code /cmodify t:TownA t:TownB}) was
 * therefore granted or refused depending on the iteration order of that set: the
 * resident of TownA got PLAYER from the first entry and NONE back from the
 * second, one they are not a resident of. The same chest opened or stayed locked
 * after a restart.
 * <p/>
 * The rule now lives in {@link Towny#raise}, so it can be checked without a
 * server or a copy of Towny.
 */
public class TownyAccessLevelTest {

    private static Permission town(String name, Permission.Access access) {
        return new Permission(name, Permission.Type.TOWN, access);
    }

    @Test
    public void aTownThePlayerIsNotInDoesNotRevokeAnotherTownsAccess() {
        Permission grantedBy = town("TownA", Permission.Access.PLAYER);
        Permission notIn = town("TownB", Permission.Access.PLAYER);

        // TownA granted PLAYER, then TownB (the player is not a resident) is
        // simply not applicable - it must not lower anything
        Permission.Access after = Towny.raise(Permission.Access.PLAYER, Permission.Access.NONE, notIn);

        assertEquals("a permission that does not apply lowered the access that another town granted",
                Permission.Access.PLAYER, after);

        // and the same in the other order
        Permission.Access before = Towny.raise(Permission.Access.NONE, Permission.Access.PLAYER, grantedBy);

        assertEquals(Permission.Access.PLAYER, before);
    }

    @Test
    public void theHighestGrantWins() {
        Permission playerEntry = town("TownA", Permission.Access.PLAYER);
        Permission adminEntry = town("TownB", Permission.Access.ADMIN);

        assertEquals(Permission.Access.ADMIN,
                Towny.raise(Permission.Access.PLAYER, Permission.Access.ADMIN, adminEntry));
        assertEquals("ADMIN was lowered back to PLAYER by a lesser entry",
                Permission.Access.ADMIN,
                Towny.raise(Permission.Access.ADMIN, Permission.Access.PLAYER, playerEntry));
    }

    @Test
    public void theEntryItselfCapsWhatItCanGrant() {
        // "/cmodify t:TownA" creates a PLAYER entry; the player being the mayor
        // of that town must not turn a plain entry into an ADMIN one
        Permission playerEntry = town("TownA", Permission.Access.PLAYER);

        assertEquals("an entry capped at PLAYER granted ADMIN",
                Permission.Access.PLAYER,
                Towny.raise(Permission.Access.NONE, Permission.Access.ADMIN, playerEntry));

        // a NONE entry grants nothing at all
        Permission revoked = town("TownA", Permission.Access.NONE);

        assertEquals(Permission.Access.NONE,
                Towny.raise(Permission.Access.NONE, Permission.Access.ADMIN, revoked));
    }

    @Test
    public void anEntryWithoutALevelIsAPlainGrant() {
        // a row written before the access level was stored, or hand-edited:
        // Permission.decodeJSON() reads a missing level as PLAYER, and this must
        // agree with it
        Permission bare = new Permission("TownA", Permission.Type.TOWN);

        assertEquals(Permission.Access.PLAYER,
                Towny.raise(Permission.Access.NONE, Permission.Access.PLAYER, bare));
        assertEquals("a bare entry acted as an ADMIN grant",
                Permission.Access.PLAYER,
                Towny.raise(Permission.Access.NONE, Permission.Access.ADMIN, bare));
    }

    @Test
    public void nullsAreSafe() {
        Permission entry = town("TownA", Permission.Access.PLAYER);

        assertEquals("a null current level must read as NONE",
                Permission.Access.PLAYER, Towny.raise(null, Permission.Access.PLAYER, entry));
        assertSame(Permission.Access.PLAYER, Towny.raise(Permission.Access.PLAYER, null, entry));
        assertEquals("a null entry must not grant ADMIN",
                Permission.Access.PLAYER, Towny.raise(Permission.Access.NONE, Permission.Access.ADMIN, null));
    }
}
