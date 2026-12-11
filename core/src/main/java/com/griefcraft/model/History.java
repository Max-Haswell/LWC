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

import com.griefcraft.lwc.LWC;
import com.griefcraft.util.StringUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class History {

    /**
     * The history type defines what this History object is for, such as TRANSACTION.
     * <p/>
     * Ordering <b>must</b> remain constant as internally, the ordinal is used and
     * if ordering is changed, LWC will experience undefined behaviour.
     */
    public enum Type {

        /**
         * Designates that this history object is for a transaction - e.g when a protection is removed
         */
        TRANSACTION

    }

    /**
     * The status of this History object; most often ACTIVE or INACTIVE.
     * <p/>
     * As with {@link Type}, the ordering <b>must</b> remain constant and not change.
     */
    public enum Status {

        /**
         * This type is still active
         */
        ACTIVE,

        /**
         * For some reason the type is now inactive. Most likely the
         * protection was removed by the player
         */
        INACTIVE
    }

    /**
     * History id in the database
     */
    private int id;

    /**
     * Affected protection id
     */
    private int protectionId;

    /**
     * The protection known for this history object
     */
    private Protection protection;

    /**
     * The player that caused the history action to be created
     */
    private String player;

    /**
     * The x coordinate of the history item
     */
    private int x;

    /**
     * The y coordinate of the history item
     */
    private int y;

    /**
     * The z coordinate of the history item
     */
    private int z;

    /**
     * The history type, e.g TRANSACTION
     */
    private Type type = Type.TRANSACTION;

    /**
     * The status (ACTIVE or INACTIVE normally)
     */
    private Status status = Status.INACTIVE;

    /**
     * Metadata about the transaction. An example of one entry would be
     * for iConomy prices to be pushed in here. Any module can modify the
     * meta data and add their own data about the transaction.
     */
    private String[] metadata;

    /**
     * The seconds (since linux epoch) this History object was created
     */
    private long timestamp;

    /**
     * If the history val exists in the database
     */
    private boolean exists = false;

    /**
     * If the history object was modified
     */
    private boolean modified = false;

    /**
     * If the History object is waiting to be flushed to the database
     */
    private boolean saving = false;

    public History() {
        // set some defaults to account for stupidness
        status = Status.INACTIVE;
        metadata = new String[0];
    }

    /**
     * @return true if the history object should be synced to the database
     */
    public boolean wasModified() {
        return modified;
    }

    /**
     * Mark the object as loaded from the database.
     * <p/>
     * {@code resolveHistory()} fills the object through the regular setters, and
     * every one of them sets {@code modified = true}. A history row that was
     * merely <i>read</i> therefore counted as changed, and
     * {@code Protection.checkAndSaveHistory()} wrote it straight back - once per
     * interaction with the protection, while {@code id} was not even known yet.
     * A load is not a change.
     */
    public void markClean() {
        this.modified = false;
    }

    /**
     * Identity of the row.
     * <p/>
     * {@code Protection.historyCache} is a {@code HashSet<History>} and History
     * had no equals()/hashCode(), so it compared references: the same row read
     * twice (once through {@code createHistoryObject()}, once through
     * {@code loadHistory()}) was stored twice, and being "modified" (see above)
     * each copy was written back again. Rows are identified by their id; an
     * object without an id yet falls back to identity, so two unsaved history
     * objects are never merged.
     */
    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }

        if (!(object instanceof History)) {
            return false;
        }

        History other = (History) object;

        if (id != other.id) {
            return false;
        }

        return id != 0 || other == this;
    }

    @Override
    public int hashCode() {
        return id;
    }

    /**
     * @return the Protection this history value is associated with
     */
    public Protection getProtection() {
        // attempt to load the protection if it hasn't been loaded yet
        if (protection == null) {
            LWC lwc = LWC.getInstance();

            // a history row can be inspected while LWC is not running (the
            // instance is null after /reload or a disable, and the database may
            // not be connected yet); the dereference used to throw instead of
            // simply answering "no protection"
            if (lwc == null || lwc.getPhysicalDatabase() == null) {
                return null;
            }

            this.protection = lwc.getPhysicalDatabase().loadProtection(protectionId);
        }

        return protection;
    }

    /**
     * Add a string of data to the stored metadata
     *
     * @param data
     */
    public void addMetaData(String data) {
        // metadata can be null: setMetaData(null) is what a row without a
        // metadata column produces, and the NPE below aborted the history write
        String[] current = getMetadata();
        String[] temp = new String[current.length + 1];
        System.arraycopy(current, 0, temp, 0, current.length);

        // push the data to the end of the temporary array
        // array.length doesn't start at 0, so we can be sure this is valid
        temp[current.length] = data;

        // we're okey
        this.metadata = temp;
        this.modified = true;
    }

    /**
     * Check if the metadata contains a given key
     *
     * @param key
     * @return
     */
    public boolean hasKey(String key) {
        return getMetaDataStartsWith(key + "=") != null;
    }

    /**
     * Get a boolean value from the metadata using the key (key=value)
     *
     * @param key
     * @return
     */
    public boolean getBoolean(String key) {
        String metadata = getMetaDataStartsWith(key + "=");

        // a bare "discount=" (no value) is one character shorter than the prefix
        // the substring starts at, and a hand-edited row can hold exactly that:
        // StringIndexOutOfBoundsException out of an access check
        if (metadata == null) {
            return false;
        }

        int start = (key + "=").length();

        return metadata.length() > start && Boolean.parseBoolean(metadata.substring(start).trim());
    }

    /**
     * Get a String value from the metadata using the key (key=value)
     *
     * @param key
     * @return
     */
    public String getString(String key) {
        String metadata = getMetaDataStartsWith(key + "=");

        int start = (key + "=").length();

        if (metadata == null || metadata.length() <= start) {
            return "";
        }

        return metadata.substring(start);
    }

    /**
     * Get an integer value from the metadata using the key (key=value)
     *
     * @param key
     * @return
     */
    public int getInteger(String key) {
        String metadata = getMetaDataStartsWith(key + "=");

        if (metadata == null) {
            return 0;
        }

        // metadata is free-form text that an admin can edit in the database (it
        // is how \"creator=\" is stored). A value that is not a number used to
        // throw NumberFormatException while a history row was being read.
        int start = (key + "=").length();

        if (metadata.length() <= start) {
            return 0;
        }

        try {
            return Integer.parseInt(metadata.substring(start).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Get a double value from the metadata using the key (key=value)
     *
     * @param key
     * @return
     */
    public double getDouble(String key) {
        String metadata = getMetaDataStartsWith(key + "=");

        if (metadata == null) {
            return 0;
        }

        // same free-form metadata as getInteger(): a value that is not a number
        // (a charge written as text, or a hand edit) used to throw
        // NumberFormatException while the history row was being displayed
        int start = (key + "=").length();

        if (metadata.length() <= start) {
            return 0;
        }

        try {
            return Double.parseDouble(metadata.substring(start).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Get a metadata that starts with a specific string
     *
     * @param startsWith
     * @return the full metadata if a match is found, otherwise NULL
     */
    public String getMetaDataStartsWith(String startsWith) {
        for (String temp : getMetadata()) {
            if (temp != null && temp.startsWith(startsWith)) {
                return temp;
            }
        }

        return null;
    }

    /**
     * Remove a string of known data from the stored metadata
     *
     * @param data
     * @return true if the given metadata was successfully removed
     */
    public boolean removeMetaData(String data) {
        // Arrays.asList() returns a fixed-size list backed by the array: calling
        // remove() on it throws UnsupportedOperationException, not a no-op. So
        // every "remove this key" call blew up with a runtime exception. Copy it
        // into a real ArrayList first (and keep the caller's array untouched).
        List<String> temp = new ArrayList<String>(Arrays.asList(getMetadata()));
        int expected = metadata.length - 1;

        temp.remove(data);

        // that went better than expected
        this.metadata = temp.toArray(new String[temp.size()]);
        this.modified = true;

        return metadata.length == expected;
    }

    /**
     * Set the cached protection this History object belongs to save a query or two later on
     *
     * @param protection
     */
    public void setProtection(Protection protection) {
        if (protection == null) {
            return;
        }

        this.protection = protection;
        this.protectionId = protection.getId();
    }

    /**
     * @return true if this History object exists in the database
     */
    public boolean doesExist() {
        return exists;
    }

    /**
     * Set if the History object exists in the database
     *
     * @param exists
     */
    public void setExists(boolean exists) {
        this.exists = exists;
        this.modified = true;
    }

    /**
     * @return a STRING representation of the metadata for use in the database
     */
    public String getSafeMetaData() {
        // Plain concatenation, not StringUtil.join(): the values may contain a
        // space ("destroyer=Notch of the server"), and join() trims the whole
        // result - which the reader does not (it only trims keys/values), so a
        // space at either end of an entry was silently lost on every save.
        StringBuilder builder = new StringBuilder();
        String[] entries = getMetadata();

        for (int index = 0; index < entries.length; index++) {
            if (index > 0) {
                builder.append(',');
            }

            builder.append(entries[index] == null ? "" : entries[index]);
        }

        return builder.toString();
    }

    /**
     * The metadata array, never null.
     *
     * @return the metadata
     */
    private String[] getMetadata() {
        if (metadata == null) {
            metadata = new String[0];
        }

        return metadata;
    }

    /**
     * Sync this history object to the database when possible
     */
    public void save() {
        // if it was not modified, no point in saving it :-)
        if (!modified || saving) {
            return;
        }

        LWC lwc = LWC.getInstance();

        // find the protection the history object is attached to
        Protection protection = getProtection();

        // no protection? weird, just sync anyway
        if (protection == null) {
            saveNow();
            return;
        }

        // nothing queues the row without the flush thread: it is null between
        // LWC.destruct() and the next load(), and after a startup that never
        // created it. Protection.save() then answers without queueing anything,
        // yet the flag below stayed true for the rest of the object's life - so
        // every later save() of this history row returned at the top and the row
        // was never written, not even after the database came back. modified is
        // left alone, i.e. the next save() simply tries again.
        if (lwc.getDatabaseThread() == null) {
            return;
        }

        // wait!
        this.saving = true;

        // ensure the protection knows about us
        protection.checkHistory(this);

        // save it when possible
        protection.save();
    }

    /**
     * Force the history object to be saved immediately
     */
    public void saveNow() {
        // saveNow() is reached from the flush thread as well as from a command,
        // and the database can be gone (reload, disable, failed startup): the old
        // dereference threw and the queued history row was lost for good.
        if (LWC.getInstance().getPhysicalDatabase() == null) {
            // the row stays modified so a later save() tries again, but the
            // "waiting to be flushed" flag has to be dropped here as well:
            // save() bails out at the top for a row that still looks queued, so
            // leaving it set meant the history row was never written, even once
            // the database was back.
            this.saving = false;
            return;
        }

        LWC.getInstance().getPhysicalDatabase().saveHistory(this);
        this.modified = false;
        this.saving = false;
    }

    /**
     * Alias for {@see save}
     */
    public void sync() {
        save();
    }

    /**
     * Remove this history object from the database
     * TODO: broadcast an event
     */
    public void remove() {
        if (LWC.getInstance().getPhysicalDatabase() == null) {
            return;
        }

        LWC.getInstance().getPhysicalDatabase().removeHistory(id);
        this.modified = false;
    }

    public int getId() {
        return id;
    }

    public int getProtectionId() {
        return protectionId;
    }

    public String getPlayer() {
        return player;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public Type getType() {
        return type;
    }

    public Status getStatus() {
        return status;
    }

    public String[] getMetaData() {
        return getMetadata();
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setId(int id) {
        this.id = id;
        this.exists = true;
        this.modified = true;
    }

    public void setProtectionId(int protectionId) {
        this.protectionId = protectionId;
        this.modified = true;
    }

    public void setPlayer(String player) {
        this.player = player;
        this.modified = true;
    }

    public void setX(int x) {
        this.x = x;
        this.modified = true;
    }

    public void setY(int y) {
        this.y = y;
        this.modified = true;
    }

    public void setZ(int z) {
        this.z = z;
        this.modified = true;
    }

    public void setType(Type type) {
        this.type = type;
        this.modified = true;
    }

    public void setStatus(Status status) {
        this.status = status;
        this.modified = true;
    }

    public void setMetaData(String[] metadata) {
        this.metadata = metadata;
        this.modified = true;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
        this.modified = true;
    }

}
