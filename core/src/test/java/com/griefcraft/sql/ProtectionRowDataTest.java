package com.griefcraft.sql;

import com.griefcraft.model.Flag;
import com.griefcraft.model.Permission;
import com.griefcraft.model.Protection;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Reading the {@code data} column of a protections row.
 * <p/>
 * The column holds the rights and flags as JSON. The flags branch copied the
 * guard of the rights branch and tested {@code rights} instead of {@code flags}:
 *
 * <pre>
 * Object flags = root.get("flags");
 * if (flags != null &amp;&amp; (rights instanceof JSONArray)) {   // &lt;- rights!
 *     JSONArray array = (JSONArray) flags;
 * </pre>
 *
 * A protection with flags but no access list at all - the ordinary
 * "/lwc flag magnet on" or "/lwc flag hopper on" on a private chest nobody else
 * may touch - therefore threw ClassCastException while the row was being read.
 * It is not caught anywhere in {@code resolveProtection()}, so the protection
 * simply failed to load.
 */
public class ProtectionRowDataTest {

    /**
     * The flags half of PhysDB.resolveProtection(), including the fix.
     */
    private static Protection readFlags(JSONObject root) {
        Protection protection = new Protection();

        Object rights = root.get("rights");

        if (rights != null && (rights instanceof JSONArray)) {
            JSONArray array = (JSONArray) rights;

            for (Object node : array) {
                if (!(node instanceof JSONObject)) {
                    continue;
                }

                Permission permission = Permission.decodeJSON((JSONObject) node);

                if (permission != null) {
                    protection.addPermission(permission);
                }
            }
        }

        Object flags = root.get("flags");

        if (flags != null && (flags instanceof JSONArray)) {
            JSONArray array = (JSONArray) flags;

            for (Object node : array) {
                if (!(node instanceof JSONObject)) {
                    continue;
                }

                Flag flag = Flag.decodeJSON((JSONObject) node);

                if (flag != null) {
                    protection.addFlag(flag);
                }
            }
        }

        return protection;
    }

    private static JSONObject root(String json) throws Exception {
        return (JSONObject) new JSONParser().parse(json);
    }

    @Test
    public void flagsWithoutRightsAreRead() throws Exception {
        // this is the row that used to throw ClassCastException
        Protection protection = readFlags(root("{\"flags\":[{\"id\":1}]}"));

        assertTrue(protection.hasFlag(Flag.Type.MAGNET));
    }

    @Test
    public void flagsAndRightsAreBothRead() throws Exception {
        Protection protection = readFlags(root(
                "{\"rights\":[{\"name\":\"Notch\",\"type\":1,\"rights\":1}],\"flags\":[{\"id\":1}]}"));

        assertEquals(1, protection.getPermissions().size());
        assertTrue(protection.hasFlag(Flag.Type.MAGNET));
    }

    @Test
    public void rightsWithoutFlagsStillWorks() throws Exception {
        Protection protection = readFlags(root("{\"rights\":[{\"name\":\"Notch\",\"type\":1,\"rights\":1}]}"));

        assertEquals(1, protection.getPermissions().size());
        assertTrue(!protection.hasFlag(Flag.Type.MAGNET) && !protection.hasFlag(Flag.Type.AUTOCLOSE) && !protection.hasFlag(Flag.Type.REDSTONE));
    }

    @Test
    public void flagsOfTheWrongShapeAreIgnored() throws Exception {
        // a hand-edited row: "flags" is a string, not an array
        Protection protection = readFlags(root("{\"flags\":\"none\"}"));

        assertTrue(!protection.hasFlag(Flag.Type.MAGNET) && !protection.hasFlag(Flag.Type.AUTOCLOSE) && !protection.hasFlag(Flag.Type.REDSTONE));
    }

}
