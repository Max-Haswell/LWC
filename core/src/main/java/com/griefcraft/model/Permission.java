/*
 * Copyright 2011 Tyler Blair. All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification, are
 * permitted provided that the following conditions are met:
 *
 *    1. Redistributions of source code must retain the above copyright notice, this list of
 *       conditions and the following disclaimer.
 *
 *    2. Redistributions in binary form must reproduce the above copyright notice, this list
 *       of conditions and the following disclaimer in the documentation and/or other materials
 *       provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE AUTHOR ''AS IS'' AND ANY EXPRESS OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE AUTHOR OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
 * ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 * The views and conclusions contained in the software and documentation are those of the
 * authors and contributors and should not be interpreted as representing official policies,
 * either expressed or implied, of anybody else.
 */

package com.griefcraft.model;

import com.griefcraft.util.Colors;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.UUIDRegistry;
import org.json.simple.JSONObject;

public class Permission {

    /**
     * The access level
     * The ordering of this enum <b>MUST NOT</b> change as ordinal values are used internally.
     */
    public enum Access {

        /**
         * The player has no access
         */
        NONE,

        /**
         * The player has rights that of a regular player
         */
        PLAYER,

        /**
         * The player has admin rights
         */
        ADMIN;

        @Override
        public String toString() {
            return StringUtil.capitalizeFirstLetter(super.toString());
        }
    }

    /**
     * The type this permission applies to.
     * The ordering of this enum <b>MUST NOT</b> change as ordinal values are used internally.
     */
    public enum Type {
        /**
         * Applies to a specific group of players
         */
        GROUP,

        /**
         * Applies to a specific player
         */
        PLAYER,

        /**
         * Unused / reserved, has been used before
         */
        RESERVED,

        /**
         * Applies to citizens of a Towny town
         */
        TOWN,

        /**
         * Allows a specific item (such as a key) to open the protection when interacted with in hand
         */
        ITEM,

        /**
         * Applies to members of a WorldGuard region
         */
        REGION;

        @Override
        public String toString() {
            return StringUtil.capitalizeFirstLetter(super.toString());
        }
    }

    /**
     * The entity this applies to
     */
    private String name;

    /**
     * The type of access used for the permission
     */
    private Type type;

    /**
     * The access the permission has to the protection
     */
    private Access access = Access.PLAYER;

    /**
     * If the permission is not synchronized to the database
     */
    private boolean isVolatile = false;

    public Permission() {
    }

    public Permission(String name) {
        this.name = name;
    }

    public Permission(String name, Type type) {
        this(name);
        this.type = type;
    }

    public Permission(String name, Type type, Access access) {
        this(name, type);
        this.access = access;
    }

    /**
     * Encode the Permission object to a JSONObject
     *
     * @return
     */
    public JSONObject encodeToJSON() {
        JSONObject object = new JSONObject();

        object.put("name", name);
        object.put("type", getType().ordinal());
        object.put("rights", getAccess().ordinal());

        return object;
    }

    /**
     * Decode a JSONObject into a Permission object
     *
     * @param node
     * @return
     */
    public static Permission decodeJSON(JSONObject node) {
        Permission permission = new Permission();

        // "rights" and "type" are read out of the JSON column, which an admin
        // can edit and which a backup can carry over from another build. A
        // missing entry gave null, and the unboxing to Long threw an NPE, while
        // a value written as a string ("rights":"Admin") threw
        // ClassCastException - both from inside resolveProtection(), i.e. the
        // whole protection failed to load.
        Access access = decodeAccess(node.get("rights"));

        // The values are stored as longs internally, despite us passing an int
        Object name = node.get("name");
        permission.setName(name == null ? null : name.toString());
        permission.setType(typeAt(numberAt(node.get("type"))));
        permission.setAccess(access);

        return permission;
    }

    /**
     * Read the access level out of the untyped JSON column.
     * <p/>
     * Ordinal 0 is {@link Access#NONE}, but in this column it means "player
     * rights", not "no rights": the 4.0 conversion of the LWC3 {@code rights}
     * table copied the old numbers over unchanged (0 = player, 1 = admin, see
     * {@code PhysDB.doUpdate400_2}), and LWC 4 only writes 1 or 2. So a stored
     * 0 can only be one of those converted rows, and an entry that names no
     * level at all is a right as well. Both answer PLAYER.
     * <p/>
     * This must not be "cleaned up" into returning NONE for a 0: every access
     * a chest had on a database converted from LWC 3 would be revoked at once
     * on the next load.
     *
     * @param value the raw JSON value, may be null
     * @return the access level, never null
     */
    static Access decodeAccess(Object value) {
        if (value instanceof Number) {
            return promotedAccess(((Number) value).intValue());
        }

        if (value != null) {
            try {
                return promotedAccess(Integer.parseInt(value.toString().trim()));
            } catch (NumberFormatException e) {
                // an entry that names no level still grants access
            }
        }

        return Access.PLAYER;
    }

    /**
     * The access a stored ordinal stands for, with 0 read as PLAYER.
     *
     * @param ordinal the stored value
     * @return the access level, never null
     */
    private static Access promotedAccess(int ordinal) {
        Access access = accessAt(ordinal);

        return access == Access.NONE ? Access.PLAYER : access;
    }

    /**
     * Read a number out of the untyped JSON column.
     * <p/>
     * json-simple hands back a Long for a plain number in the file, but a
     * hand-edited or converted file can hold it as a string, and the entry can
     * be missing altogether.
     *
     * @param value the raw JSON value, may be null
     * @return the number, or 0 when it cannot be read
     */
    private static int numberAt(Object value) {
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }

        if (value != null) {
            try {
                return Integer.parseInt(value.toString().trim());
            } catch (NumberFormatException e) {
                // fall through to the default below
            }
        }

        return 0;
    }

    /**
     * The access level at the given ordinal, or PLAYER when it is out of range.
     *
     * @param ordinal the stored value
     * @return a valid access level
     */
    public static Access accessAt(int ordinal) {
        Access[] values = Access.values();

        return ordinal < 0 || ordinal >= values.length ? Access.PLAYER : values[ordinal];
    }

    /**
     * The permission type at the given ordinal, or PLAYER when it is out of
     * range.
     *
     * @param ordinal the stored value
     * @return a valid permission type
     */
    public static Type typeAt(int ordinal) {
        Type[] values = Type.values();

        return ordinal < 0 || ordinal >= values.length ? Type.PLAYER : values[ordinal];
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder();
        builder.append(Colors.Yellow);
        if (type == Type.PLAYER) {
            builder.append(UUIDRegistry.formatPlayerName(getName()));
        } else {
            builder.append(getName());
        }
        builder.append(Colors.White);
        builder.append(" (");
        builder.append(Colors.Green);
        builder.append(getType());
        builder.append(Colors.White);
        builder.append(") ");

        if (getAccess() == Access.ADMIN) {
        builder.append(Colors.White);
            builder.append("(");
            builder.append(Colors.Red);
            builder.append("ADMIN");
        builder.append(Colors.White);
            builder.append(")");
        }
        return builder.toString();
        // return String.format("Permission = { protection=%d name=%s rights=%d type=%s }", protectionId, name, rights, typeToString(rights));
    }

    public String getName() {
        return name;
    }

    public Access getAccess() {
        return access;
    }

    public Type getType() {
        return type;
    }

    public void setName(String name) {
        this.name = name;
    }

    public void setAccess(Access access) {
        this.access = access;
    }

    public void setType(Type type) {
        this.type = type;
    }

    public void setVolatile(boolean isVolatile) {
        this.isVolatile = isVolatile;
    }

    public boolean isVolatile() {
        return isVolatile;
    }

}
