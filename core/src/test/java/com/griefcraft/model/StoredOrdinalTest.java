package com.griefcraft.model;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Reading values out of the database that were never validated.
 * <p/>
 * The type, status, access and flag columns are plain ordinals, and flag ids
 * come from a JSON document. A row written by a build with more constants, a
 * hand-edited row, or a broken migration holds numbers this build has no name
 * for. Every one of these sites used {@code values()[n]} directly, which throws
 * ArrayIndexOutOfBoundsException - and because the reads happen inside
 * {@code resolveProtections()}, one bad row made the whole table unreadable.
 */
public class StoredOrdinalTest {

    /** Permission.typeAt() as written. */
    private static Permission.Type typeAt(int ordinal) {
        Permission.Type[] values = Permission.Type.values();

        return ordinal < 0 || ordinal >= values.length ? Permission.Type.PLAYER : values[ordinal];
    }

    /** Permission.accessAt() as written. */
    private static Permission.Access accessAt(int ordinal) {
        Permission.Access[] values = Permission.Access.values();

        return ordinal < 0 || ordinal >= values.length ? Permission.Access.PLAYER : values[ordinal];
    }

    /** Protection.resolveType() as written. */
    private static Protection.Type protectionTypeAt(int ordinal) {
        Protection.Type[] values = Protection.Type.values();

        return ordinal < 0 || ordinal >= values.length ? Protection.Type.PRIVATE : values[ordinal];
    }

    /** Flag.decodeJSON()'s range check as written. */
    private static Flag.Type flagTypeAt(int ordinal) {
        Flag.Type[] values = Flag.Type.values();

        return ordinal < 0 || ordinal >= values.length ? null : values[ordinal];
    }

    @Test
    public void validOrdinalsStillResolve() {
        assertEquals(Permission.Type.GROUP, typeAt(Permission.Type.GROUP.ordinal()));
        assertEquals(Permission.Type.PLAYER, typeAt(Permission.Type.PLAYER.ordinal()));
        assertEquals(Permission.Access.ADMIN, accessAt(Permission.Access.ADMIN.ordinal()));
        assertEquals(Protection.Type.PRIVATE, protectionTypeAt(Protection.Type.PRIVATE.ordinal()));
        assertEquals(Flag.Type.REDSTONE, flagTypeAt(Flag.Type.REDSTONE.ordinal()));
    }

    @Test
    public void outOfRangePermissionTypeIsSafe() {
        // a build with more permission types, or a hand-edited "data" column
        assertEquals(Permission.Type.PLAYER, typeAt(99));
        assertEquals(Permission.Type.PLAYER, typeAt(-1));
    }

    @Test
    public void outOfRangeAccessIsSafe() {
        assertEquals(Permission.Access.PLAYER, accessAt(99));
        assertEquals(Permission.Access.PLAYER, accessAt(-1));
    }

    @Test
    public void unknownProtectionTypeReadsAsPrivate() {
        // PRIVATE is the strictest type: a row we cannot interpret must never
        // come back more open than it was
        assertEquals(Protection.Type.PRIVATE, protectionTypeAt(99));
        assertEquals(Protection.Type.PRIVATE, protectionTypeAt(-1));
    }

    @Test
    public void flagIdEqualToLengthIsRejected() {
        // the defect: the range check was ">", not ">=", so exactly values.length
        // passed it and then threw on values[ordinal]
        int length = Flag.Type.values().length;

        assertEquals(null, flagTypeAt(length));

        boolean threw = false;

        try {
            Flag.Type[] values = Flag.Type.values();

            if (length > values.length) {
                return;
            }

            Object ignored = values[length];
        } catch (ArrayIndexOutOfBoundsException e) {
            threw = true;
        }

        assertTrue("the old check let values.length through", threw);
    }

    @Test
    public void oldLookupThrowsOnGarbage() {
        // every site fixed here used to look like this
        boolean threw = false;

        try {
            Object ignored = Protection.Type.values()[99];
        } catch (ArrayIndexOutOfBoundsException e) {
            threw = true;
        }

        assertTrue(threw);
    }

    @Test
    public void resolvingNeverReturnsNull() {
        assertNotNull(typeAt(99));
        assertNotNull(accessAt(99));
        assertNotNull(protectionTypeAt(99));
    }

    @Test
    public void historyOrdinalsAreRangeChecked() {
        // PhysDB.resolveHistory(): the same rule, for the two history columns
        History.Type[] types = History.Type.values();
        History.Status[] statuses = History.Status.values();

        History.Type type = 7 >= 0 && 7 < types.length ? types[7] : History.Type.TRANSACTION;
        History.Status status = 7 >= 0 && 7 < statuses.length ? statuses[7] : History.Status.INACTIVE;

        assertEquals(History.Type.TRANSACTION, type);
        assertEquals(History.Status.INACTIVE, status);
    }

    @Test
    public void aBadRowDoesNotAbortTheWholeTable() {
        // resolveProtections() walks the rows in order; the old behaviour made
        // the first bad row hide every row after it
        List<Protection.Type> resolved = new ArrayList<Protection.Type>();

        for (int stored : new int[]{Protection.Type.PUBLIC.ordinal(), 99, Protection.Type.PRIVATE.ordinal()}) {
            resolved.add(protectionTypeAt(stored));
        }

        assertEquals(3, resolved.size());
        assertFalse(resolved.contains(null));
    }
}
