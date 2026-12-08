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

package com.griefcraft.io;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Flag;
import com.griefcraft.model.Permission;
import com.griefcraft.model.Protection;
import com.griefcraft.sql.PhysDB;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

import java.sql.Timestamp;
import java.text.ParseException;
import java.text.SimpleDateFormat;

public class RestorableProtection implements Restorable {

    /**
     * The id in the database
     */
    private int id;

    /**
     * The protection type
     */
    private int protectionType;

    /**
     * The block id
     */
    private int blockId;

    /**
     * The protection owner
     */
    private String owner;

    /**
     * The world the protection is int
     */
    private String world;

    /**
     * The x coordinate
     */
    private int x;

    /**
     * The y coordinate
     */
    private int y;

    /**
     * The z coordinate
     */
    private int z;

    /**
     * Data for the protection (acls, flags)
     */
    private String data;

    /**
     * Epoch when it was created
     */
    private long created;

    /**
     * Epoch when it was last updated
     */
    private long updated;

    public int getType() {
        return 0; // TODO ENUM ENUM ENUM ENUM ENUM ENUM
    }

    public void restore() {
        LWC lwc = LWC.getInstance();

        // A backup is a file on disk: it can be truncated, edited by hand or come
        // from a build with more protection types. An ordinal outside the enum
        // used to throw ArrayIndexOutOfBoundsException in the middle of a restore,
        // which aborted every remaining protection in the file.
        Protection.Type[] types = Protection.Type.values();

        if (protectionType < 0 || protectionType >= types.length) {
            System.out.println("[Backup] Skipping protection at " + world + " " + x + "," + y + "," + z
                    + ": unknown protection type " + protectionType);
            return;
        }

        // "data" is the JSON with rights and flags - it must NOT go into the
        // password column, which is what the old code did: every restored
        // protection ended up with the JSON as its password and lost all ACLs,
        // flags and its real password.
        String password = "";
        JSONObject root = parseData();

        if (root != null) {
            Object stored = root.remove("password");

            if (stored != null) {
                password = stored.toString();
            }
        }

        Protection protection;

        // The restore runs in an async task, and the database can be gone by the
        // time it reaches a row: /lwc admin reload database disposes the old one,
        // and a failed startup leaves none at all. The dereference below threw an
        // NPE that aborted the whole restore file.
        PhysDB database = lwc.getPhysicalDatabase();

        if (database == null) {
            System.out.println("[Backup] Cannot restore protection at " + world + " " + x + "," + y + "," + z
                    + ": LWC is not connected to a database");
            return;
        }

        // an entity protection has no block: restoring it as a block protection
        // would protect the coordinates the entity happened to stand on
        Object entity = root != null ? root.get("entity") : null;

        if (entity != null && !entity.toString().trim().isEmpty()) {
            protection = database.registerEntityProtection(entity.toString(),
                    types[protectionType], world, owner, x, y, z);
        } else {
            protection = database.registerProtection(blockId, types[protectionType],
                    world, owner, password, x, y, z);
        }

        if (protection == null) {
            System.out.println("[Backup] Could not restore protection at " + world + " " + x + "," + y + "," + z);
            return;
        }

        applyData(protection, root);

        // keep the dates the protection had when it was backed up, otherwise the
        // whole database looks like it was created today
        if (created > 0) {
            protection.setCreation(new Timestamp(created * 1000L).toString());
        }

        if (updated > 0) {
            protection.setLastAccessed(updated);
        }

        protection.save();
    }

    /**
     * Parse the JSON data of this restorable
     *
     * @return the parsed object, or null if there is nothing usable
     */
    private JSONObject parseData() {
        if (data == null || data.trim().isEmpty()) {
            return null;
        }

        try {
            Object parsed = new JSONParser().parse(data);

            return parsed instanceof JSONObject ? (JSONObject) parsed : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Apply the rights and flags of a parsed backup entry to a protection
     *
     * @param protection the freshly registered protection
     * @param root       the parsed JSON, may be null
     */
    private void applyData(Protection protection, JSONObject root) {
        if (root == null || protection == null) {
            return;
        }

        Object rights = root.get("rights");

        if (rights instanceof JSONArray) {
            for (Object node : (JSONArray) rights) {
                if (!(node instanceof JSONObject)) {
                    continue;
                }

                try {
                    Permission permission = Permission.decodeJSON((JSONObject) node);

                    if (permission != null) {
                        protection.addPermission(permission);
                    }
                } catch (Exception e) {
                    // a single unreadable entry must not cost the whole protection
                    System.out.println("[Backup] Skipping unreadable right in " + world + " " + x + "," + y + "," + z);
                }
            }
        }

        Object flags = root.get("flags");

        if (flags instanceof JSONArray) {
            for (Object node : (JSONArray) flags) {
                if (!(node instanceof JSONObject)) {
                    continue;
                }

                try {
                    Flag flag = Flag.decodeJSON((JSONObject) node);

                    if (flag != null) {
                        protection.addFlag(flag);
                    }
                } catch (Exception e) {
                    System.out.println("[Backup] Skipping unreadable flag in " + world + " " + x + "," + y + "," + z);
                }
            }
        }
    }

    /**
     * Wrap a protection object around a RestorableProtection object
     *
     * @param protection
     * @return
     */
    public static RestorableProtection wrapProtection(Protection protection) {
        if (protection == null) {
            return null;
        }

        try {
            RestorableProtection rprotection = new RestorableProtection();
            rprotection.id = protection.getId();
            rprotection.protectionType = protection.getType().ordinal();
            rprotection.blockId = protection.getBlockId();
            rprotection.owner = protection.getOwner();
            rprotection.world = protection.getWorld();
            rprotection.x = protection.getX();
            rprotection.y = protection.getY();
            rprotection.z = protection.getZ();
            // the backup has no separate password field, so it travels inside the
            // JSON; older backups simply do not have the key and restore as ""
            JSONObject data = new JSONObject();
            data.putAll(protection.getData());

            if (protection.getPassword() != null) {
                data.put("password", protection.getPassword());
            }

            // same for the entity: a protection of an item frame or a chest in a
            // minecart has no block to restore, only the UUID
            if (protection.getEntity() != null) {
                data.put("entity", protection.getEntity());
            }

            rprotection.data = data.toJSONString();
            rprotection.created = parseCreation(protection.getCreation());
            rprotection.updated = protection.getLastAccessed();

            return rprotection;
        } catch (Exception e) {
            // A protection with an unreadable date used to be dropped from the
            // backup entirely: the ParseException (and a NullPointerException
            // for a null/empty date) made wrapProtection() return null, and the
            // caller then threw on the null it was handed - inside a catch that
            // only logs. So a backup could silently miss whole protections.
            System.out.println("Failed to wrap protection: " + protection + " " + e.getMessage());
            return null;
        }
    }

    /**
     * The epoch seconds of a stored creation date.
     * <p/>
     * The date column is a string written by {@link java.sql.Timestamp}, and
     * rows from older builds or from hand-edited databases are not always in
     * that exact format. A date we cannot read must not cost the protection
     * itself, so it degrades to 0 ("unknown"), which restore treats as "leave
     * the new row's own date alone".
     *
     * @param creation the stored date, possibly null or not parsable
     * @return epoch seconds, or 0 when there is nothing usable
     */
    static long parseCreation(String creation) {
        if (creation == null || creation.trim().isEmpty()) {
            return 0;
        }

        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(creation.trim()).getTime() / 1000;
        } catch (ParseException e) {
            return 0;
        }
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public int getProtectionType() {
        return protectionType;
    }

    public void setProtectionType(int protectionType) {
        this.protectionType = protectionType;
    }

    public int getBlockId() {
        return blockId;
    }

    public void setBlockId(int blockId) {
        this.blockId = blockId;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public String getWorld() {
        return world;
    }

    public void setWorld(String world) {
        this.world = world;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public int getY() {
        return y;
    }

    public void setY(int y) {
        this.y = y;
    }

    public int getZ() {
        return z;
    }

    public void setZ(int z) {
        this.z = z;
    }

    public String getData() {
        return data;
    }

    public void setData(String data) {
        this.data = data;
    }

    public long getCreated() {
        return created;
    }

    public void setCreated(long created) {
        this.created = created;
    }

    public long getUpdated() {
        return updated;
    }

    public void setUpdated(long updated) {
        this.updated = updated;
    }
}
