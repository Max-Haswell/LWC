package com.griefcraft.model;

import org.json.simple.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Decoding one rights or flag entry out of a protection's {@code data} column.
 * <p/>
 * Both decoders unboxed what they found in the JSON:
 * <ul>
 * <li>{@code Permission.decodeJSON()} cast {@code node.get("rights")} straight
 * to {@code Long} and {@code node.get("name")} to {@code String}. An entry
 * without a value threw a NullPointerException, and one written as a string
 * ("rights": "Admin", which a hand-edited row or a converted backup can hold)
 * threw ClassCastException. Neither is caught, so the whole protection failed
 * to load.</li>
 * <li>{@code Flag.decodeJSON()} called {@code node.get("id").toString()}, so an
 * entry without an id did the same.</li>
 * </ul>
 * The JSON values are the real json-simple types; no database and no server are
 * involved.
 */
public class RowJsonDecodingTest {

    @SuppressWarnings("unchecked")
    private static JSONObject entry(Object id, Object type, Object rights) {
        JSONObject node = new JSONObject();
        node.put("name", "Notch");

        if (id != null) {
            node.put("id", id);
        }

        if (type != null) {
            node.put("type", type);
        }

        if (rights != null) {
            node.put("rights", rights);
        }

        return node;
    }

    @Test
    public void aNormalEntryIsRead() {
        Permission permission = Permission.decodeJSON(entry(null, 1L, 2L));

        assertEquals("Notch", permission.getName());
        assertEquals(Permission.Type.PLAYER, permission.getType());
        assertEquals(Permission.Access.ADMIN, permission.getAccess());
    }

    @Test
    public void aStringRightsValueIsReadInsteadOfThrowing() {
        // used to throw ClassCastException: (Long) "Admin"
        Permission permission = Permission.decodeJSON(entry(null, "1", "2"));

        assertEquals(Permission.Type.PLAYER, permission.getType());
        assertEquals(Permission.Access.ADMIN, permission.getAccess());
    }

    @Test
    public void aMissingRightsValueIsNotAnNpe() {
        // used to throw NullPointerException: ((Long) null).intValue()
        Permission permission = Permission.decodeJSON(entry(null, null, null));

        assertEquals("Notch", permission.getName());
        // ordinal 0 is NONE, which decodeJSON lifts to PLAYER: the entry grants
        // access, it just does not name a level
        assertEquals(Permission.Access.PLAYER, permission.getAccess());
    }

    @Test
    public void anUnknownOrdinalFallsBackInsteadOfThrowing() {
        Permission permission = Permission.decodeJSON(entry(null, 99L, 99L));

        assertEquals(Permission.Type.PLAYER, permission.getType());
        assertEquals(Permission.Access.PLAYER, permission.getAccess());
    }

    @Test
    public void aStoredZeroIsAPlayerRight() {
        // ordinal 0 is NONE in the enum, but in this column it means "player
        // rights": the 4.0 conversion of the LWC3 rights table copied 0 = player
        // / 1 = admin over unchanged, and LWC 4 itself only writes 1 and 2.
        // Reading it as NONE would revoke every right of a converted database
        // on the next load, so this must stay PLAYER.
        assertEquals(Permission.Access.PLAYER, Permission.decodeJSON(entry(null, 1L, 0L)).getAccess());
        assertEquals(Permission.Access.PLAYER, Permission.decodeJSON(entry(null, "1", "0")).getAccess());
    }

    @Test
    public void aFlagWithoutAnIdIsIgnored() {
        JSONObject node = new JSONObject();

        // used to throw NullPointerException: node.get("id").toString()
        assertNull(Flag.decodeJSON(node));
    }

    @Test
    public void aFlagWithAStringIdIsRead() {
        JSONObject node = new JSONObject();
        node.put("id", "1");

        Flag flag = Flag.decodeJSON(node);

        assertEquals(Flag.Type.MAGNET, flag.getType());
    }
}
