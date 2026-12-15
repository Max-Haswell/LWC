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

package com.griefcraft.sql;

import com.griefcraft.cache.ProtectionCache;
import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Flag;
import com.griefcraft.model.History;
import com.griefcraft.model.Permission;
import com.griefcraft.model.Protection;
import com.griefcraft.modules.limits.LimitsModule;
import com.griefcraft.scripting.Module;
import com.griefcraft.scripting.ModuleException;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.UUIDRegistry;
import com.griefcraft.util.config.ConfigLocale;
import com.griefcraft.util.config.Configuration;
import com.griefcraft.util.locale.ServerLanguage;
import org.bukkit.entity.Player;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.Locale;

public class PhysDB extends Database {

    /**
     * The JSON Parser object
     */
    /**
     * Guards against two threads reading protections at once (see
     * {@link #loadProtections(String, List)}): the statements of this class are
     * cached and shared, so a second thread that executes one closes the
     * ResultSet the first one is walking.
     */
    private static final Object RESULT_SET_LOCK = new Object();

    private final JSONParser jsonParser = new JSONParser();

    /**
     * The database version
     */
    private int databaseVersion = 0;

    /**
     * TRUE while a migration step runs.
     * <p/>
     * The row conversions of the 4.x steps load protections, and every load
     * fills the protection cache, which is sized from the configuration and
     * starts with {@code precache()} - i.e. with queries on the very tables the
     * migration is still altering. The flag keeps those lookups off the schema
     * until the steps are done.
     */
    private boolean migrating = false;

    /**
     * TRUE once this instance has created or migrated the schema.
     */
    private boolean schemaReady = false;

    /**
     * The schema version this build brings a database to (the last
     * {@code databaseVersion == n} step in {@link #performMigrationSteps}).
     */
    public static final int SCHEMA_VERSION = 7;

    /**
     * Internal key recording that the LWC3 <code>flags</code> column has been
     * converted.
     * <p/>
     * Needed because the column cannot always be dropped: engines older than
     * SQLite 3.35 / MySQL 5.6 do not implement <code>ALTER ... DROP COLUMN</code>,
     * so the column stays and the <code>SELECT flags</code> probe above keeps
     * finding it. Without this mark every start would convert the same rows
     * again - harmless, but it walks the whole table and rewrites rows for
     * nothing, forever.
     */
    private static final String LEGACY_FLAGS_CONVERTED = "legacy.flags.converted";

    /**
     * The number of protections that should exist
     */
    private int protectionCount = 0;

    public PhysDB() {
        super();
    }

    public PhysDB(Type currentType) {
        super(currentType);
    }

    /**
     * Decrement the known protection counter
     */
    public void decrementProtectionCount() {
        decrementProtectionCount(1);
    }

    /**
     * Decrement the known protection counter by several rows.
     * <p/>
     * The counter never goes below zero. It used to be a plain
     * {@code protectionCount--} per id of a bulk removal, whether or not that id
     * still had a row: a second admin command over an overlapping list, or a
     * cleanup that had already deleted some of the ids, pushed the counter
     * negative. {@link #hasAllProtectionsCached()} then compared the cache size
     * against a negative number, answered "yes, everything is cached" while the
     * cache was empty - and {@code loadProtection()} returns null without asking
     * the database in that state, so every locked block the cache had dropped
     * reported "no protection" and could be opened.
     *
     * @param amount how many protections were removed
     */
    public void decrementProtectionCount(int amount) {
        if (amount <= 0) {
            return;
        }

        protectionCount = Math.max(0, protectionCount - amount);
    }

    /**
     * Re-read the number of protections from the database.
     * <p/>
     * Bulk deletes (cleanup, purge, expire) used to leave {@link #protectionCount}
     * at its old value. That counter is what {@link #hasAllProtectionsCached()}
     * compares the cache size against, so an inflated number meant
     * <code>loadProtection()</code> kept querying the database for blocks that
     * the cache already knew about - and that is the hot path of every chest a
     * player opens.
     */
    public void refreshProtectionCount() {
        // getProtectionCount() reports its own failures
        protectionCount = getProtectionCount();

        // the rows disappeared behind the limits module's back: it caches the
        // count per player to avoid one COUNT(*) per placed block, and only the
        // registration/removal hooks ever adjust it
        invalidateLimitCounts();
    }

    /**
     * Forget the protection counts the limits module has cached.
     * <p/>
     * The bulk commands (purge, expire, cleanup, admin clear, backup restore)
     * change the number of protections with raw SQL and never go through
     * {@code Protection.remove()}, so the hooks that normally adjust the cached
     * counts are never called. Without this a player whose protections were
     * purged stays "at their limit" until the server restarts.
     */
    private void invalidateLimitCounts() {
        LWC lwc = LWC.getInstance();

        if (lwc == null) {
            // during startup the module is not loaded yet
            return;
        }

        Module rawModule = lwc.getModuleLoader().getModule(LimitsModule.class);

        if (rawModule instanceof LimitsModule) {
            ((LimitsModule) rawModule).invalidateCounts();
        }
    }

    /**
     * Check if the protection cache has all of the known protections cached
     *
     * @return
     */
    public boolean hasAllProtectionsCached() {
        if (protectionCount < 0) {
            // never claim completeness on a counter we cannot trust: answering
            // "everything is cached" is what makes loadProtection() skip the
            // database and report a locked block as unprotected
            return false;
        }

        ProtectionCache cache = LWC.getInstance().getProtectionCache();

        return cache.size() >= protectionCount;
    }

    /**
     * Fetch an object from the sql database
     *
     * @param sql
     * @param column
     * @return
     */
    private Object fetch(String sql, String column, Object... toBind) {
        try {
            int index = 1;
            PreparedStatement statement = prepare(sql);

            for (Object bind : toBind) {
                statement.setObject(index, bind);
                index++;
            }

            ResultSet set = statement.executeQuery();

            try {
                if (set.next()) {
                    return set.getObject(column);
                }
            } finally {
                set.close();
            }
        } catch (Exception e) {
            printException(e);
        }

        return null;
    }

    /**
     * Turn the result of a <code>COUNT(*)</code> fetch into a number.
     * <p/>
     * {@link #fetch} returns null when the query failed (it reports the error
     * and hands back null), and the callers used to chain
     * <code>.toString()</code> straight onto it: a query that failed on a broken
     * database therefore turned a "cannot count" into a NullPointerException
     * from the counter itself.
     *
     * @param value the fetched cell, may be null
     * @return the number, or 0 when it could not be read
     */
    private int decodeCount(Object value) {
        if (value == null) {
            return 0;
        }

        try {
            return Integer.decode(value.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Get the total amount of protections
     * @return the number of protections
     */
    public int getProtectionCount() {
        return decodeCount(fetch("SELECT COUNT(*) AS count FROM " + prefix + "protections", "count"));
    }

    /**
     * Get the amount of protections for the given protection type
     * @param type
     * @return the number of protected chests
     */
    public int getProtectionCount(Protection.Type type) {
        return decodeCount(fetch("SELECT COUNT(*) AS count FROM " + prefix + "protections WHERE type = " + type.ordinal(), "count"));
    }

    /**
     * @return the number of history items stored
     */
    public int getHistoryCount() {
        return decodeCount(fetch("SELECT COUNT(*) AS count FROM " + prefix + "history", "count"));
    }

    /**
     * Build a WHERE fragment that matches both the UUID and the name spelling of
     * an owner, because rows written before the UUID switch hold the name.
     *
     * @param column the column to compare, e.g. "owner"
     * @param player a player name or a UUID
     * @param values receives the values to bind, in order
     * @return the fragment, already using LOWER() on both sides
     */
    private String playerClause(String column, String player, List<String> values) {
        String[] keys = UUIDRegistry.storageKeys(player);
        StringBuilder clause = new StringBuilder();

        for (int i = 0; i < keys.length; i++) {
            if (i > 0) {
                clause.append(" OR ");
            }

            clause.append("LOWER(").append(column).append(") = LOWER(?)");
            values.add(keys[i]);
        }

        return clause.toString();
    }

    /**
     * Bind the player values collected by {@link #playerClause} starting at the
     * given parameter index.
     *
     * @param statement
     * @param startIndex the first parameter index to bind (1-based)
     * @param values
     * @return the next free parameter index
     */
    private int bindPlayers(PreparedStatement statement, int startIndex, List<String> values) throws SQLException {
        int index = startIndex;

        for (String value : values) {
            statement.setString(index++, value);
        }

        return index;
    }

    /**
     * Get the amount of protections a player has
     *
     * @param player
     * @return the amount of protections they have
     */
    public int getProtectionCount(String player) {
        int count = 0;

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT COUNT(*) as count FROM " + prefix + "protections WHERE " + playerClause("owner", player, values));
            bindPlayers(statement, 1, values);

            ResultSet set = statement.executeQuery();

            try {
                if (set.next()) {
                    count = set.getInt("count");
                }
            } finally {
                set.close();
            }
        } catch (SQLException e) {
            printException(e);
        }

        return count;
    }

    /**
     * Get the amount of protections a player has
     *
     * @param player
     * @return the amount of protections they have
     */
    public int getHistoryCount(String player) {
        int count = 0;

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT COUNT(*) AS count FROM " + prefix + "history WHERE " + playerClause("player", player, values));
            bindPlayers(statement, 1, values);

            ResultSet set = statement.executeQuery();

            try {
                if (set.next()) {
                    count = set.getInt("count");
                }
            } finally {
                set.close();
            }
        } catch (SQLException e) {
            printException(e);
        }

        return count;
    }

    /**
     * Get the amount of chests a player has of a specific block id
     *
     * @param player
     * @return the amount of protections they have of blockId
     */
    public int getProtectionCount(String player, int blockId) {
        int count = 0;

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT COUNT(*) AS count FROM " + prefix + "protections WHERE " + playerClause("owner", player, values) + " AND blockId = ?");
            int next = bindPlayers(statement, 1, values);
            statement.setInt(next, blockId);

            ResultSet set = statement.executeQuery();

            try {
                if (set.next()) {
                    count = set.getInt("count");
                }
            } finally {
                set.close();
            }
        } catch (SQLException e) {
            printException(e);
        }

        return count;
    }

    /**
     * Get the menu style for a player
     *
     * @param player
     * @return
     * @deprecated
     */
    public String getMenuStyle(String player) {
        return "basic";
    }

    /**
     * Load the database and do any updating required or create the tables
     */
    @Override
    public void load() {
        if (loaded) {
            return;
        }

        // Every statement below runs on this connection. A caller that ignored
        // connect() (the backup/cleanup helpers create their own PhysDB) used to
        // get a NullPointerException out of the middle of a migration step, which
        // reads like a schema problem instead of "not connected".
        if (connection == null) {
            throw new ModuleException(ServerLanguage.message("startup.schema.not-connected"));
        }

        /**
         * Updates that alter or rename a table go here
         *
         * They run against a connection that may be gone (a database server
         * that is down at startup): executeUpdateNoException() then answers
         * "failed" for every step, and if any of these renames/alters was
         * rejected the CREATE TABLE below must not run. CREATE TABLE IF NOT
         * EXISTS does not check the shape of an existing table: on a table that
         * exists but still lacks a column (the migration that adds it failed)
         * it succeeds, load() reports success, and every SELECT of that column
         * fails from then on - the server came up with no protections at all.
         */
        // FALSE once a step has been rejected: the CREATE TABLE below must not run
        // then. (The flag used to start as TRUE and be combined with &= against
        // the "this step failed" answers, i.e. a single successful step - always
        // the case on a fresh database, where 3.01 and 3.02 have nothing to do -
        // turned it FALSE and skipped creating the schema. The install then
        // disabled itself with "the database migration failed", and the admin was
        // told to fix a connection that was fine.)
        boolean failed = false;

        // Each step is asked separately so that the log can name the one that was
        // rejected: "a database migration failed" on its own leaves an admin with
        // no idea what to look at, and the steps log their reason in words a
        // server owner can act on.
        //
        // 3.01 and 3.02 run unconditionally. On a fresh install they find nothing
        // to convert and answer "no failure" - but they must not be skipped on the
        // strength of a table lookup, either: 3.02 is what renames a pre-4.0
        // database to the configured prefix, and the lookups below only ask for the
        // prefixed names. Skipping it because no prefixed table exists means the
        // old tables are never renamed and a fresh schema is created next to them.
        failed |= reportStep("3.01 (limits table)", doUpdate301());
        failed |= reportStep("3.02 (LWC3 table names)", doUpdate302());

        // Is this an existing LWC database at all?
        //
        // The steps below ALTER tables. On a FRESH install none of them exists,
        // which is not a failure - but every probe answered "failed" and the flag
        // then suppressed the CREATE TABLE below. A clean install with the shipped
        // core.yml (database.prefix: 'lwc_') therefore came up with no tables at
        // all and disabled itself with "no such table: lwc_internal". A probe only
        // counts as a failed migration when the database already holds LWC data.
        final boolean existing = hasExistingTables();

        if (existing) {
            failed |= reportStep("3.30 (last_accessed column)", doUpdate330());
            failed |= reportStep("4.0.0_1 (rights column)", doUpdate400_1());

            // 4.0.0_2 runs from performDatabaseUpdates() (it converts rows, not
            // only columns, and moves the database version on): its answer is
            // reported there.

            failed |= reportStep("4.0.0_4 (data column)", doUpdate400_4());
            failed |= reportStep("4.0.0_5 (flags column)", doUpdate400_5());
            failed |= reportStep("4.0.0_6 (history coordinates)", doUpdate400_6());
        }

        Column column;

        // An existing installation predates entity protections and has no
        // "entity" column; CREATE TABLE only helps a fresh database. A database
        // that already has the column just fails the ALTER, which is ignored.
        addColumn(prefix + "protections", "entity", "VARCHAR(64)");

        final Table protections = new Table(this, "protections");
        {
            column = new Column("id");
            column.setType("INTEGER");
            column.setPrimary(true);
            protections.add(column);

            column = new Column("owner");
            column.setType("VARCHAR(255)");
            protections.add(column);

            column = new Column("type");
            column.setType("INTEGER");
            protections.add(column);

            column = new Column("x");
            column.setType("INTEGER");
            protections.add(column);

            column = new Column("y");
            column.setType("INTEGER");
            protections.add(column);

            column = new Column("z");
            column.setType("INTEGER");
            protections.add(column);

            // The LWC3 integer "flags" column is deliberately NOT part of this
            // schema. Rights and flags have lived in the JSON "data" column since
            // 4.0, nothing reads "flags" any more, and every INSERT names its
            // columns. Declaring it here made step 4.0.0_5 find a flags column on
            // a database it had just created itself: it converted nothing, then
            // tried to drop the column, and on an engine older than SQLite 3.35
            // (no ALTER ... DROP COLUMN) it reported a failed migration - so the
            // SECOND start of a perfectly good install disabled the plugin.
            column = new Column("data");
            column.setType("TEXT");
            protections.add(column);

            column = new Column("blockId");
            column.setType("INTEGER");
            protections.add(column);

            column = new Column("world");
            column.setType("VARCHAR(255)");
            protections.add(column);

            column = new Column("password");
            column.setType("VARCHAR(255)");
            protections.add(column);

            column = new Column("date");
            column.setType("VARCHAR(255)");
            protections.add(column);

            column = new Column("last_accessed");
            column.setType("INTEGER");
            protections.add(column);

            // For protections that cover an entity (item frame, painting, minecart
            // with a chest) this holds the entity's UUID; the x/y/z columns then
            // hold where it was when the protection was made. Blocks leave it
            // empty. See docs/entity-protections.md.
            column = new Column("entity");
            column.setType("VARCHAR(64)");
            protections.add(column);
        }

        final Table history = new Table(this, "history");
        {
            column = new Column("id");
            column.setType("INTEGER");
            column.setPrimary(true);
            history.add(column);

            column = new Column("protectionId");
            column.setType("INTEGER");
            history.add(column);

            column = new Column("player");
            column.setType("VARCHAR(255)");
            history.add(column);

            column = new Column("x");
            column.setType("INTEGER");
            history.add(column);

            column = new Column("y");
            column.setType("INTEGER");
            history.add(column);

            column = new Column("z");
            column.setType("INTEGER");
            history.add(column);

            column = new Column("type");
            column.setType("INTEGER");
            history.add(column);

            column = new Column("status");
            column.setType("INTEGER");
            history.add(column);

            column = new Column("metadata");
            column.setType("VARCHAR(255)");
            history.add(column);

            column = new Column("timestamp");
            // a bigint column: "long" is not a SQL type. SQLite accepts it
            // (NUMERIC affinity), MySQL 5.7 and MariaDB reject the CREATE TABLE,
            // so a fresh MySQL install came up without a history table at all.
            column.setType("BIGINT");
            history.add(column);
        }

        final Table internal = new Table(this, "internal");
        {
            column = new Column("name");
            column.setType("VARCHAR(40)");
            column.setPrimary(true);
            column.setAutoIncrement(false);
            internal.add(column);

            column = new Column("value");
            column.setType("VARCHAR(40)");
            internal.add(column);
        }

        if (failed) {
            log(ServerLanguage.message("startup.schema.migration-failed"));

            // ... and say so. Everything below this point (loadDatabaseVersion,
            // performDatabaseUpdates, the precache) reads tables that were just
            // not created, so on a fresh install the plugin used to carry on and
            // disable itself with "no such table: lwc_internal".
            throw new ModuleException(ServerLanguage.message("startup.schema.migration-failed.short"));
        } else {
            // A CREATE TABLE can still be rejected (a read-only file, a table
            // owned by another database user, a prefix that is not valid SQL),
            // and Table.execute() used to print the stack trace and answer
            // nothing. Everything below this point reads these very tables, so
            // the failure has to stop the start here - with the statement that
            // failed - instead of surfacing as "no such table" from an
            // unrelated query later on.
            if (!protections.execute() || !history.execute() || !internal.execute()) {
                throw new ModuleException(ServerLanguage.message("startup.schema.migration-failed.short"));
            }
        }

        // Load the database version
        loadDatabaseVersion();

        // perform database upgrades
        performDatabaseUpdates();

        // get the amount of protections
        protectionCount = getProtectionCount();

        schemaReady = true;
        loaded = true;
    }

    /**
     * Log the outcome of one migration step and pass its answer on.
     *
     * @param step   the step, as it appears in the schema version history
     * @param failed TRUE if the step was rejected
     * @return the same answer
     */
    private boolean reportStep(String step, boolean failed) {
        if (failed) {
            log(ServerLanguage.message("startup.schema.step-rejected", step));
        }

        return failed;
    }

    /**
     * Rewrite player names stored in owner/player columns to UUIDs.
     * <p/>
     * Protections created by builds before the UUID switch hold the player name.
     * Reads now match both spellings, so nothing is broken without this pass, but
     * converting means a name change can no longer silently hand a protection to
     * whoever picks that name next. Names that cannot be resolved (offline-mode
     * servers, players who never joined) are left as they are - they keep working
     * through the name branch of the lookup.
     */
    private void convertPlayerNamesToUUIDs() {
        int convertedProtections = 0;
        int convertedHistory = 0;

        try {
            convertedProtections = convertColumn("protections", "id", "owner");
            convertedHistory = convertColumn("history", "id", "player");
        } catch (SQLException e) {
            // a conversion that could not read a column is not a reason to throw
            // out of load(): the names keep working through the name branch of the
            // lookup, and the next start tries again
            log(ServerLanguage.message("startup.schema.convert.uuids.failed", e.getMessage()));
            return;
        }

        if (convertedProtections > 0 || convertedHistory > 0) {
            log(ServerLanguage.message("startup.schema.convert.uuids", convertedProtections, convertedHistory));
        } else {
            log(ServerLanguage.message("startup.schema.convert.uuids.done"));
        }
    }

    /**
     * Convert the non-UUID values of one column, row by row.
     *
     * @param table
     * @param idColumn the primary key used for the update
     * @param column the column holding names or UUIDs
     * @return how many rows were rewritten
     */
    private int convertColumn(String table, String idColumn, String column) throws SQLException {
        Map<String, String> resolved = new HashMap<String, String>();
        int converted = 0;

        // Read the rows first, then write: the updates used to run while the
        // SELECT cursor was still open on the same connection, which SQLite
        // answers with "database is locked" and MySQL only tolerates as long
        // as the result is fully buffered.
        List<Integer> ids = new ArrayList<Integer>();
        List<String> uuids = new ArrayList<String>();

        PreparedStatement select = prepare("SELECT " + idColumn + ", " + column + " FROM " + prefix + table);
        ResultSet set = select.executeQuery();

        try {
            while (set.next()) {
                int id = set.getInt(idColumn);
                String value = set.getString(column);

                if (value == null || value.length() == 0 || UUIDRegistry.isValidUUID(value)) {
                    continue;
                }

                String key = value.toLowerCase(Locale.ROOT);

                if (!resolved.containsKey(key)) {
                    UUID uuid = UUIDRegistry.getUUID(value);
                    resolved.put(key, uuid != null ? uuid.toString() : null);
                }

                String uuid = resolved.get(key);

                if (uuid == null) {
                    // cannot be resolved here (offline mode); the name lookup still works
                    continue;
                }

                ids.add(id);
                uuids.add(uuid);
            }
        } finally {
            set.close();
        }

        for (int i = 0; i < ids.size(); i++) {
            PreparedStatement update = prepare("UPDATE " + prefix + table + " SET " + column + " = ? WHERE " + idColumn + " = ?");
            update.setString(1, uuids.get(i));
            update.setInt(2, ids.get(i));
            update.executeUpdate();

            converted++;
        }

        return converted;
    }

    /**
     * Perform any database updates
     */
    public void performDatabaseUpdates() {
        LWC lwc = LWC.getInstance();

        int startingVersion = databaseVersion;

        // The steps below convert rows, and converting a row loads protections
        // (which fills the cache, and the cache precaches from the database on
        // creation): none of that may reach a table that is still being altered.
        migrating = true;

        try {
            performMigrationSteps(lwc);
        } finally {
            migrating = false;
        }

        // say which schema this build expects, not the row that was just written:
        // "version 7" of an internal counter told the admin nothing, and on a
        // fresh install it was the only line that mentioned a version at all.
        //
        // The first argument is the NUMBER OF STEPS, which is what the message
        // prints ("%1% steps applied"): it used to be databaseVersion, so a
        // fresh install logged "version 7 ... 7 steps applied" whether it ran
        // seven steps or one, and the count always equalled the version.
        int steps = databaseVersion - startingVersion;

        if (steps > 0) {
            log(ServerLanguage.message("startup.schema.migrated", steps, SCHEMA_VERSION));
        } else {
            log(ServerLanguage.message("startup.schema.version", SCHEMA_VERSION));
        }
    }

    /**
     * The migration steps themselves, in version order.
     *
     * @param lwc the plugin instance
     */
    private void performMigrationSteps(LWC lwc) {
        // Indexes
        if (databaseVersion == 0) {
            // Drop old, old indexes
            log(ServerLanguage.message("startup.schema.index.dropping"));
            dropIndex("protections", "in1");
            dropIndex("protections", "in6");
            dropIndex("protections", "in7");
            dropIndex("history", "in8");
            dropIndex("history", "in9");
            dropIndex("protections", "in10");
            dropIndex("history", "in12");
            dropIndex("history", "in13");
            dropIndex("history", "in14");

            // Create our updated (good) indexes
            log(ServerLanguage.message("startup.schema.index.creating"));
            createIndex("protections", "protections_main", "x, y, z, world");
            createIndex("protections", "protections_utility", "owner");
            createIndex("history", "history_main", "protectionId");
            createIndex("history", "history_utility", "player");
            createIndex("history", "history_utility2", "x, y, z");

            // increment the database version
            incrementDatabaseVersion();
        }

        if (databaseVersion == 1) {
            log(ServerLanguage.message("startup.schema.index.internal"));
            createIndex("internal", "internal_main", "name");
            incrementDatabaseVersion();
        }

        if (databaseVersion == 2) {
            // a rejected step must not advance the version: the next start then
            // tries it again instead of leaving the old rights/flags columns
            // behind for good
            if (!doUpdate400_2()) {
                incrementDatabaseVersion();
            }
        }

        if (databaseVersion == 3) {
            createIndex("protections", "protections_type", "type");
            incrementDatabaseVersion();
        }

        if (databaseVersion == 4) {
            // a database with rows whose internal table has no version yet
            // (restored dump, a step that failed halfway); the config can also be
            // absent in a test or a backup helper that loads a schema on its own,
            // and a NullPointerException here reads like a broken database
            List<String> blacklistedBlocks = lwc == null || lwc.getConfiguration() == null ? new ArrayList<String>()
                    : lwc.getConfiguration().getStringList("optional.blacklistedBlocks", new ArrayList<String>());

            if (blacklistedBlocks == null) {
                blacklistedBlocks = new ArrayList<String>();
            }

            // 154 is the hopper block id on every 1.7/1.8 API; Material#getId() does
            // not exist there, so the id is kept as a literal
            final String hopperId = "154";

            if (!blacklistedBlocks.contains(hopperId)) {
                blacklistedBlocks.add(hopperId);

                if (lwc != null && lwc.getConfiguration() != null) {
                    lwc.getConfiguration().setProperty("optional.blacklistedBlocks", blacklistedBlocks);
                }

                // The key is written into the comment layout of the file instead of
                // through Configuration.save(), which rewrites the whole YAML and
                // drops every explanation above every key: the first start of a
                // fresh install would otherwise leave the admin with an
                // undocumented config (the same rewriting happens in steps 5 and 6).
                saveConfigText("core.yml", ConfigLocale.appendToKey(readConfigText("core.yml"),
                        "blacklistedBlocks:", Arrays.asList("    - " + hopperId)));

                Configuration.reload();

                if (lwc != null) {
                    lwc.log(ServerLanguage.message("startup.schema.hopper.added"));
                    lwc.log(ServerLanguage.message("startup.schema.hopper.explain"));
                    lwc.log(ServerLanguage.message("startup.schema.hopper.remove", hopperId));
                }
            }

            incrementDatabaseVersion();
        }

        if (databaseVersion == 5) {
            // Check the exact paths: getKeys() returns the keys relative to the
            // node, so a full path never matched and the section was re-added even
            // when the server owner had already configured or removed it. Numeric
            // ids (146) are still accepted for older core.yml files.
            Configuration configuration = lwc == null ? null : lwc.getConfiguration();
            boolean foundTrappedChest = configuration == null;

            List<String> blockKeys = configuration == null ? null : configuration.getKeys("protections.blocks");

            if (blockKeys != null) {
                for (String key : blockKeys) {
                    String bare = key.toLowerCase(Locale.ROOT);

                    if (bare.equals("trapped_chest") || bare.equals("146")) {
                        foundTrappedChest = true;
                        break;
                    }
                }
            }

            if (!foundTrappedChest) {
                if (configuration != null) {
                    configuration.setProperty("protections.blocks.trapped_chest.enabled", true);
                    configuration.setProperty("protections.blocks.trapped_chest.autoRegister", "private");
                }

                // inserted above the first block of protections.blocks: the file
                // keeps one shape no matter what the admin has configured, and
                // every comment above it stays where it was
                saveConfigText("core.yml", ConfigLocale.insertAfterKey(readConfigText("core.yml"),
                        "blocks:", Arrays.asList("        trapped_chest:", "            enabled: true",
                                "            autoRegister: private")));

                Configuration.reload();

                if (lwc != null) {
                    lwc.log(ServerLanguage.message("startup.schema.trapped.added"));
                    lwc.log(ServerLanguage.message("startup.schema.trapped.explain"));
                    lwc.log(ServerLanguage.message("startup.schema.trapped.remove"));
                }
            }

            incrementDatabaseVersion();
        }

        if (databaseVersion == 6) {
            convertPlayerNamesToUUIDs();
            incrementDatabaseVersion();
        }
    }

    /**
     * Read one of LWC's config files as text.
     *
     * @param name the file name in the plugin folder
     * @return its content, or null when it cannot be read
     */
    private String readConfigText(String name) {
        LWC lwc = LWC.getInstance();

        if (lwc == null || lwc.getConfiguration() == null) {
            return null;
        }

        File file = new File(lwc.getConfiguration().getFile().getParentFile(), name);
        InputStream stream = null;

        try {
            stream = new FileInputStream(file);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return out.toString("UTF-8");
        } catch (IOException e) {
            return null;
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException e) {
                }
            }
        }
    }

    /**
     * Write one of LWC's config files as text.
     * <p/>
     * Failures are not propagated: the value is already in the in-memory
     * configuration, so a config file that cannot be written costs the comment
     * layout of this change, not the startup.
     *
     * @param name    the file name in the plugin folder
     * @param content the new content, or null to keep the file as it is
     */
    private void saveConfigText(String name, String content) {
        LWC lwc = LWC.getInstance();

        if (content == null || lwc == null || lwc.getConfiguration() == null) {
            return;
        }

        File file = new File(lwc.getConfiguration().getFile().getParentFile(), name);
        OutputStream stream = null;

        try {
            stream = new FileOutputStream(file);
            stream.write(content.getBytes("UTF-8"));
        } catch (IOException e) {
            log("Could not write " + name + ": " + e.getMessage());
        } finally {
            if (stream != null) {
                try {
                    stream.close();
                } catch (IOException e) {
                }
            }
        }
    }

    /**
     * Increment the database version
     */
    public void incrementDatabaseVersion() {
        setDatabaseVersion(++databaseVersion);
    }

    /**
     * Set the database version and sync it to the database
     *
     * @param databaseVersion
     */
    public void setDatabaseVersion(int databaseVersion) {
        // set it locally
        this.databaseVersion = databaseVersion;

        // ship it to the database
        try {
            PreparedStatement statement = prepare("UPDATE " + prefix + "internal SET value = ? WHERE name = ?");
            statement.setInt(1, databaseVersion);
            statement.setString(2, "version");

            int updated = statement.executeUpdate();

            // An UPDATE against a row that is not there touches nothing and
            // reports no error. The "version" row is normally created by
            // loadDatabaseVersion(), but a database restored from a dump or a
            // table whose rows were removed by hand has none - and then every
            // migration counted as "not yet stored" and ran again on each start.
            if (updated == 0) {
                PreparedStatement insert = prepare("INSERT INTO " + prefix + "internal (name, value) VALUES(?, ?)");
                insert.setString(1, "version");
                insert.setInt(2, databaseVersion);
                insert.executeUpdate();
            }
        } catch (SQLException e) {
            // An empty catch here hid every failed upgrade: the version stayed
            // at the old value in the database while the in-memory copy moved
            // on, so the same migration ran again on the next start - and, if
            // it was only half applied, forever. printException() rethrows, so
            // it cannot be used here (the version write happens during startup),
            // but the failure must at least be visible.
            LWC lwc = LWC.getInstance();

            if (lwc != null) {
                lwc.log(ServerLanguage.message("startup.schema.version.unstored", databaseVersion, e.getMessage()));
            }
        }
    }

    /**
     * Get a value in the internal table
     *
     * @param key
     * @return the value found, otherwise NULL if none exists
     */
    public String getInternal(String key) {
        try {
            PreparedStatement statement = prepare("SELECT value FROM " + prefix + "internal WHERE name = ?");
            statement.setString(1, key);

            ResultSet set = statement.executeQuery();
            if (set.next()) {
                String value = set.getString("value");
                set.close();
                return value;
            }
            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return null;
    }

    /**
     * Set a value in the internal table
     *
     * @param key
     * @param value
     */
    public void setInternal(String key, String value) {
        try {
            PreparedStatement statement = prepare("INSERT INTO " + prefix +"internal (name, value) VALUES (?, ?)");
            statement.setString(1, key);
            statement.setString(2, value);

            statement.executeUpdate();
        } catch (SQLException e) {
            // Already exists
            try {
                PreparedStatement statement = prepare("UPDATE " + prefix + "internal SET value = ? WHERE name = ?");
                statement.setString(1, value) ;
                statement.setString(2, key);

                statement.executeUpdate();
            } catch (SQLException ex) {
                // Something bad went wrong
                printException(ex);
            }
        }
    }

    /**
     * Parse an integer, falling back to the given default.
     *
     * @param value        the text to parse, may be null
     * @param defaultValue what to answer when it is not a number
     * @return the parsed number, or the default
     */
    private static int parseIntOr(String value, int defaultValue) {
        if (value == null) {
            return defaultValue;
        }

        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * Load the database internal version.
     * <p/>
     * A version row that is not there is created; a version row that cannot be
     * <em>read</em> is not. The two used to be the same: the whole block was one
     * {@code catch (Exception)}, so a missing table, a locked file or a dropped
     * connection all fell into "the row does not exist", a fresh row was
     * inserted and the in-memory version stayed 0 - i.e. every migration step
     * ran again (indexes, the rights conversion, the config edits) on a database
     * that was only unreadable for a moment. The insert then failed just as
     * silently ({@code catch (SQLException) {}}), so the next start did it all
     * over again.
     *
     * @return the version this build found, or 0 for a database without one
     * @throws ModuleException when the version row exists but cannot be read or written
     */
    public int loadDatabaseVersion() {
        boolean found = false;

        try {
            PreparedStatement statement = prepare("SELECT value FROM " + prefix + "internal WHERE name = ?");
            statement.setString(1, "version");

            ResultSet set = statement.executeQuery();

            try {
                if (set.next()) {
                    found = true;

                    // the value column is text: a hand-edited or truncated row used
                    // to throw NumberFormatException, and the catch then *inserted*
                    // a second "version" row into the internal table. A value that
                    // is not a number keeps the version as it is instead.
                    databaseVersion = parseIntOr(set.getString("value"), databaseVersion);
                }
            } finally {
                set.close();
            }
        } catch (SQLException e) {
            throw new ModuleException(ServerLanguage.message("startup.schema.version.unreadable", e.getMessage()), e);
        }

        if (!found) {
            // a database imported from a dump, or one whose internal rows were
            // removed by hand: store the version this build starts from
            try {
                PreparedStatement statement = prepare("INSERT INTO " + prefix + "internal (name, value) VALUES(?, ?)");
                statement.setString(1, "version");
                statement.setInt(2, databaseVersion);
                statement.executeUpdate();
            } catch (SQLException e) {
                throw new ModuleException(ServerLanguage.message("startup.schema.version.unstored", databaseVersion, e.getMessage()), e);
            }
        }

        return databaseVersion;
    }

    /**
     * Load the protection that covers an entity.
     *
     * @param entityUuid the entity's UUID as a string
     * @return the protection, or null if the entity is not protected
     */
    public Protection loadEntityProtection(String entityUuid) {
        if (entityUuid == null || entityUuid.trim().isEmpty()) {
            return null;
        }

        try {
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE entity = ?");
            statement.setString(1, entityUuid);

            Protection protection = resolveProtection(statement);

            if (protection != null) {
                LWC.getInstance().getProtectionCache().addProtection(protection);
            }

            return protection;
        } catch (SQLException e) {
            printException(e);
        }

        return null;
    }

    /**
     * Register a protection that covers an entity instead of a block.
     * <p/>
     * The block columns stay empty (blockId 0); x/y/z keep where the entity was
     * at the time, which is only informational.
     *
     * @param entityUuid entity UUID as a string
     * @param type       protection type
     * @param world      world name
     * @param player     owner (UUID or name; normalised on the way in)
     * @param x          entity x
     * @param y          entity y
     * @param z          entity z
     * @return the created protection, or null on failure
     */
    public Protection registerEntityProtection(String entityUuid, Protection.Type type, String world, String player, int x, int y, int z) {
        try {
            PreparedStatement statement = prepare("INSERT INTO " + prefix + "protections (blockId, type, world, owner, password, x, y, z, date, last_accessed, entity) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");

            String ownerKey = UUIDRegistry.toStorageKey(player);

            statement.setInt(1, 0);
            statement.setInt(2, type.ordinal());
            statement.setString(3, world);
            statement.setString(4, ownerKey);
            statement.setString(5, "");
            statement.setInt(6, x);
            statement.setInt(7, y);
            statement.setInt(8, z);
            statement.setString(9, new Timestamp(new Date().getTime()).toString());
            statement.setLong(10, System.currentTimeMillis() / 1000L);
            statement.setString(11, entityUuid);

            statement.executeUpdate();

            Protection protection = loadEntityProtection(entityUuid);

            if (protection != null) {
                if (LWC.getInstance().isHistoryEnabled()) {
                    History transaction = protection.createHistoryObject();
                    transaction.setPlayer(ownerKey);
                    transaction.setType(History.Type.TRANSACTION);
                    transaction.setStatus(History.Status.ACTIVE);
                    transaction.addMetaData("creator=" + player);
                    transaction.saveNow();
                }

                protectionCount++;
            }

            return protection;
        } catch (SQLException e) {
            printException(e);
        }

        return null;
    }

    /**
     * Load a protection with the given id
     *
     * @param id
     * @return the Chest object
     */
    public Protection loadProtection(int id) {
        // the protection cache
        ProtectionCache cache = LWC.getInstance().getProtectionCache();

        // check if the protection is already cached
        Protection cached = cache.getProtectionById(id);
        if (cached != null) {
            return cached;
        }

        try {
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE id = ?");
            statement.setInt(1, id);

            Protection protection = resolveProtection(statement);

            if (protection != null) {
                cache.addProtection(protection);
                return protection;
            }
        } catch (SQLException e) {
            printException(e);
        }

        return null;
    }

    /**
     * Load protections using a specific type
     *
     * @param type
     * @return the Protection object
     */
    public List<Protection> loadProtectionsUsingType(Protection.Type type) {
        try {
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE type = ?");
            statement.setInt(1, type.ordinal());

            return resolveProtections(statement);
        } catch (SQLException e) {
            printException(e);
        }

        return new ArrayList<Protection>();
    }

    /**
     * Resolve one protection from a ResultSet. The ResultSet is not closed.
     *
     * @param set
     * @return
     */
    public Protection resolveProtection(ResultSet set) {
        try {
            Protection protection = new Protection();

            int protectionId = set.getInt("id");
            int x = set.getInt("x");
            int y = set.getInt("y");
            int z = set.getInt("z");
            int blockId = set.getInt("blockId");
            int type = set.getInt("type");
            String world = set.getString("world");
            String owner = set.getString("owner");
            String password = set.getString("password");
            String date = set.getString("date");
            long lastAccessed = set.getLong("last_accessed");
            String entity = set.getString("entity");

            protection.setId(protectionId);
            protection.setX(x);
            protection.setY(y);
            protection.setZ(z);
            protection.setBlockId(blockId);
            protection.setType(resolveType(type));
            protection.setWorld(world);
            protection.setOwner(owner);
            protection.setPassword(password);
            protection.setCreation(date);
            protection.setLastAccessed(lastAccessed);
            // every SELECT above already reads the column; without this line the
            // entity protection came back as a protection of the block at 0,0,0
            // and isEntityProtection() was false, so /centity protections were
            // invisible to /cinfo, /cunlockentity and cleanup
            protection.setEntity(entity);

            // check for oh so beautiful data!
            String data = set.getString("data");

            if (data == null || data.trim().isEmpty()) {
                protection.markClean();
                return protection;
            }

            // rev up them JSON parsers!
            Object object = null;

            try {
                object = jsonParser.parse(data);
            } catch (Exception e) {
                protection.markClean();
                return protection;
            } catch (Error e) {
                protection.markClean();
                return protection;
            }

            if (!(object instanceof JSONObject)) {
                protection.markClean();
                return protection;
            }

            // obtain the root
            JSONObject root = (JSONObject) object;
            protection.getData().putAll(root);

            // Attempt to parse rights
            Object rights = root.get("rights");

            if (rights != null && (rights instanceof JSONArray)) {
                JSONArray array = (JSONArray) rights;

                for (Object node : array) {
                    // we only want to use the maps
                    if (!(node instanceof JSONObject)) {
                        continue;
                    }

                    JSONObject map = (JSONObject) node;

                    // decode the map
                    Permission permission = Permission.decodeJSON(map);

                    // bingo!
                    if (permission != null) {
                        protection.addPermission(permission);
                    }
                }
            }

            // Attempt to parse flags
            //
            // This tested `rights` instead of `flags`: a row with no rights at
            // all but with flags (the usual "/lwc flag magnet on" on a chest
            // with no access list) threw ClassCastException on
            // (JSONArray) flags below - caught nowhere, so the whole protection
            // failed to load and nothing said why.
            Object flags = root.get("flags");
            if (flags != null && (flags instanceof JSONArray)) {
                JSONArray array = (JSONArray) flags;

                for (Object node : array) {
                    if (!(node instanceof JSONObject)) {
                        continue;
                    }

                    JSONObject map = (JSONObject) node;

                    Flag flag = Flag.decodeJSON(map);

                    if (flag != null) {
                        protection.addFlag(flag);
                    }
                }
            }

            // the object was read, not changed: without this line every
            // protection the cache loaded counted as modified, and the first
            // save() (an interaction with the chest, an access check) wrote the
            // row back with nothing different from what was on disk
            protection.markClean();
            return protection;
        } catch (SQLException e) {
            printException(e);
            return null;
        }
    }

    /**
     * Resolve every protection from a result set
     *
     * @param set
     * @return
     */
    private List<Protection> resolveProtections(ResultSet set) {
        List<Protection> protections = new ArrayList<Protection>();

        try {
            while (set.next()) {
                Protection protection = resolveProtection(set);

                if (protection != null) {
                    protections.add(protection);
                }
            }
        } catch (SQLException e) {
            printException(e);
        }

        return protections;
    }

    /**
     * Resolve a list of protections from a statement
     *
     * @param statement
     * @return
     */
    private List<Protection> resolveProtections(PreparedStatement statement) {
        List<Protection> protections = new ArrayList<Protection>();
        ResultSet set = null;

        try {
            set = statement.executeQuery();
            protections = resolveProtections(set);
        } catch (SQLException e) {
            printException(e);
        } finally {
            if (set != null) {
                try {
                    set.close();
                } catch (SQLException e) {
                }
            }
        }

        return protections;
    }

    /**
     * Resolve the first protection from a statement
     *
     * @param statement
     * @return
     */
    private Protection resolveProtection(PreparedStatement statement) {
        List<Protection> protections = resolveProtections(statement);

        if (protections.size() == 0) {
            return null;
        }

        return protections.get(0);
    }

    /**
     * Fill the protection cache as much as possible with protections
     * Caches the most recent protections
     */
    public void precache() {
        // called from the 4.x migration steps as well, on an instance whose
        // schema is still being altered (and from the cache's own constructor,
        // which runs before this handle is even connected): there is nothing to
        // read there, and reading anyway ran a query on a table without the new
        // columns - the SQLException it threw aborted the conversion that had
        // just written the rows
        if (migrating || !schemaReady) {
            return;
        }

        LWC lwc = LWC.getInstance();
        ProtectionCache cache = lwc.getProtectionCache();

        // clear the cache incase we're working on a dirty cache
        clearCacheSafely(lwc, cache);

        // and re-read how many protections there are: the commands that call
        // this (purge, expire, admin query) delete rows with bulk SQL and never
        // go through removeProtection(), which is the only place that keeps this
        // counter up to date. A stale (too high) count makes
        // hasAllProtectionsCached() answer false forever, so every block lookup
        // keeps hitting the database even though the cache is complete.
        protectionCount = getProtectionCount();

        // the same commands change how many protections a player owns, and the
        // limits module caches that number per player
        invalidateLimitCounts();

        int precacheSize = lwc.getConfiguration().getInt("core.precache", -1);

        if (precacheSize == -1) {
            precacheSize = lwc.getConfiguration().getInt("core.cacheSize", 10000);
        }

        try {
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections ORDER BY id DESC LIMIT ?");
            statement.setInt(1, precacheSize);
            statement.setFetchSize(10);

            // scrape the protections from the result set now
            List<Protection> protections = resolveProtections(statement);

            // throw all of the protections in
            //
            // Adding them is not thread safe either: /lwc admin backup restore
            // restores in an asynchronous task and then calls this method, and
            // the cache is a plain LinkedHashMap that the main thread reads and
            // writes on every block interaction. clearCacheSafely() above hops
            // to the main thread, but the old code then filled the cache again
            // from the calling thread - so the restore could corrupt the cache
            // or throw ConcurrentModificationException inside a player's click,
            // and the protections it "precached" were not reliably visible.
            fillCacheSafely(lwc, cache, protections);
        } catch (SQLException e) {
            printException(e);
        }
    }

    /**
     * Add protections to the cache on the main thread.
     * <p/>
     * Counterpart of {@link #clearCacheSafely(LWC, ProtectionCache)}: see there
     * for why the cache may only be touched from the server thread.
     *
     * @param lwc         the plugin instance
     * @param cache       the cache to fill
     * @param protections the protections to add
     */
    private static void fillCacheSafely(LWC lwc, ProtectionCache cache, final List<Protection> protections) {
        if (protections.isEmpty()) {
            return;
        }

        if (lwc.getPlugin().getServer().isPrimaryThread()) {
            for (Protection protection : protections) {
                cache.addProtection(protection);
            }

            return;
        }

        final List<Protection> toCache = new ArrayList<Protection>(protections);

        try {
            Future<?> fill = lwc.getPlugin().getServer().getScheduler().callSyncMethod(lwc.getPlugin(), new Callable<Object>() {
                public Object call() {
                    ProtectionCache mainCache = LWC.getInstance().getProtectionCache();

                    for (Protection protection : toCache) {
                        mainCache.addProtection(protection);
                    }

                    return null;
                }
            });

            fill.get();
        } catch (Exception e) {
            // server shutting down, or the task was rejected: the cache is then
            // simply not pre-filled, which only costs database lookups
            System.out.println(ServerLanguage.message("cache.fill.failed", e.getMessage()));
        }
    }

    /**
     * Drop the protection cache, whatever thread the caller is on.
     * <p/>
     * The bulk commands ({@code /lwc admin clear}, {@code /lwc admin cleanup},
     * a backup restore) delete rows with plain SQL, so nothing evicts the
     * protections they removed: each block kept answering as locked until its
     * entry was collected. They all run off the main thread, so the actual clear
     * has to stay on it - see {@link #clearCacheSafely(LWC, ProtectionCache)}.
     */
    public void clearCache() {
        LWC lwc = LWC.getInstance();

        if (lwc == null) {
            return;
        }

        clearCacheSafely(lwc, lwc.getProtectionCache());
    }

    /**
     * Clear the protection cache on the main thread.
     * <p/>
     * {@code precache()} is reached from asynchronous threads as well -
     * {@code /lwc admin backup restore} restores in one - while the cache is
     * read and written by the main thread on every block interaction. The cache
     * is a plain {@link java.util.LinkedHashMap} in access order, so clearing it
     * from another thread can corrupt it or throw
     * {@code ConcurrentModificationException} inside a player's click. When we
     * are not on the main thread, hop over and wait for it.
     *
     * @param lwc   the plugin instance
     * @param cache the cache to clear
     */
    private static void clearCacheSafely(LWC lwc, ProtectionCache cache) {
        if (lwc.getPlugin().getServer().isPrimaryThread()) {
            cache.clear();
            return;
        }

        try {
            Future<?> reset = lwc.getPlugin().getServer().getScheduler().callSyncMethod(lwc.getPlugin(), new Callable<Object>() {
                public Object call() {
                    LWC.getInstance().getProtectionCache().clear();
                    return null;
                }
            });

            reset.get();
        } catch (Exception e) {
            // the server is shutting down and can no longer schedule tasks:
            // clearing the cache is best effort at that point
            System.out.println(ServerLanguage.message("cache.reset.failed", e.getMessage()));
        }
    }

    /**
     * Load a protection at the given coordinates
     *
     * @param x
     * @param y
     * @param z
     * @return the Protection object
     */
    public Protection loadProtection(String worldName, int x, int y, int z) {
        return loadProtection(worldName, x, y, z, false);
    }

    /**
     * Load a protection at the given coordinates
     *
     * @param x
     * @param y
     * @param z
     * @param ignoreProtectionCount
     * @return the Protection object
     */
    private Protection loadProtection(String worldName, int x, int y, int z, boolean ignoreProtectionCount) {
        // the unique key to use in the cache
        String cacheKey = worldName + ":" + x + ":" + y + ":" + z;

        // the protection cache
        ProtectionCache cache = LWC.getInstance().getProtectionCache();

        // check if the protection is already cached
        Protection cached = cache.getProtection(cacheKey);
        if (cached != null) {
            // System.out.println("loadProtection() => CACHE HIT");
            return cached;
        }

        // Is it possible that there are protections in the cache?
        if (!ignoreProtectionCount && hasAllProtectionsCached()) {
            // System.out.println("loadProtection() => HAS_ALL_PROTECTIONS_CACHED");
            return null; // nothing was in the cache, nothing assumed to be in the database
        }
        // System.out.println("loadProtection() => QUERYING");

        try {
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE x = ? AND y = ? AND z = ? AND world = ?");
            statement.setInt(1, x);
            statement.setInt(2, y);
            statement.setInt(3, z);
            statement.setString(4, worldName);

            Protection protection = resolveProtection(statement);

            if (protection != null) {
                // cache the protection
                cache.addProtection(protection);
            }

            return protection;
        } catch (SQLException e) {
            printException(e);
        }

        return null;
    }

    /**
     * Load all protections (use sparingly !!)
     *
     * @return
     */
    public List<Protection> loadProtections() {
        try {
            // not the cached statement: this is the full table scan, it takes the
            // longest to read, and every caller of it runs on its own thread
            // (backup, cleanup, /lwc admin) - with a shared handle, a player
            // lookup on the main thread truncated the scan mid-way and the backup
            // silently held only the rows read so far
            synchronized (RESULT_SET_LOCK) {
                PreparedStatement statement = prepareUncached("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections");

                try {
                    return resolveProtections(statement);
                } finally {
                    try {
                        statement.close();
                    } catch (SQLException e) {
                    }
                }
            }
        } catch (Exception e) {
            printException(e);
        }

        return new ArrayList<Protection>();
    }

    /**
     * Load the first protection within a block's radius
     *
     * @param world
     * @param baseX
     * @param baseY
     * @param baseZ
     * @param radius
     * @return list of Protection objects found
     */
    public List<Protection> loadProtections(String world, int baseX, int baseY, int baseZ, int radius) {
        if (hasAllProtectionsCached()) {
            ProtectionCache cache = LWC.getInstance().getProtectionCache();
            List<Protection> protections = new ArrayList<Protection>();

            if (cache.size() < 1000) {
                for (Protection protection : cache.getReferences().keySet()) {
                    int x = protection.getX();
                    int y = protection.getY();
                    int z = protection.getZ();

                    if (x >= baseX - radius && x <= baseX + radius && y >= baseY - radius && y <= baseY + radius && z >= baseZ - radius && z <= baseZ + radius) {
                        protections.add(protection);
                    }
                }
            } else {
                // Inclusive bounds, the same as the SQL branch below and the
                // cache scan above. With "<" the far edge of the radius was
                // never looked at, so a magnetic chest with an even radius
                // pulled items from an area shifted towards -x/-y/-z (#449).
                for (int x = baseX - radius; x <= baseX + radius; x++) {
                    for (int y = baseY - radius; y <= baseY + radius; y++) {
                        for (int z = baseZ - radius; z <= baseZ + radius; z++) {
                            Protection protection = cache.getProtection(world + ":" + x + ":" + y + ":" + z);

                            if (protection != null) {
                                protections.add(protection);
                            }
                        }
                    }
                }
            }

            return protections;
        }

        try {
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE world = ? AND x >= ? AND x <= ? AND y >= ? AND y <= ? AND z >= ? AND z <= ?");

            statement.setString(1, world);
            statement.setInt(2, baseX - radius);
            statement.setInt(3, baseX + radius);
            statement.setInt(4, baseY - radius);
            statement.setInt(5, baseY + radius);
            statement.setInt(6, baseZ - radius);
            statement.setInt(7, baseZ + radius);

            // same reason as loadProtections(): this one can return many rows and
            // is called from the cleanup/backup threads as well
            synchronized (RESULT_SET_LOCK) {
                return resolveProtections(statement);
            }
        } catch (Exception e) {
            printException(e);
        }

        return new ArrayList<Protection>();
    }

    /**
     * Remove all protections for a given player
     *
     * @param player
     * @return the amount of protections removed
     */
    public int removeProtectionsByPlayer(String player) {
        int removed = 0;

        for (Protection protection : loadProtectionsByPlayer(player)) {
            protection.remove();
            removed ++;
        }

        return removed;
    }

    /**
     * Load all protections in the coordinate ranges
     *
     * @param world
     * @param x1
     * @param x2
     * @param y1
     * @param y2
     * @param z1
     * @param z2
     * @return list of Protection objects found
     */
    public List<Protection> loadProtections(String world, int x1, int x2, int y1, int y2, int z1, int z2) {
        try {
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE world = ? AND x >= ? AND x <= ? AND y >= ? AND y <= ? AND z >= ? AND z <= ?");

            statement.setString(1, world);
            statement.setInt(2, x1);
            statement.setInt(3, x2);
            statement.setInt(4, y1);
            statement.setInt(5, y2);
            statement.setInt(6, z1);
            statement.setInt(7, z2);

            return resolveProtections(statement);
        } catch (Exception e) {
            printException(e);
        }

        return new ArrayList<Protection>();
    }

    /**
     * Load protections by a player
     *
     * @param player
     * @return
     */
    public List<Protection> loadProtectionsByPlayer(String player) {
        List<Protection> protections = new ArrayList<Protection>();

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE " + playerClause("owner", player, values));
            bindPlayers(statement, 1, values);

            return resolveProtections(statement);
        } catch (Exception e) {
            printException(e);
        }

        return protections;
    }

    /**
     * Load protections by a player
     *
     * @param player
     * @param start
     * @param count
     * @return
     */
    public List<Protection> loadProtectionsByPlayer(String player, int start, int count) {
        List<Protection> protections = new ArrayList<Protection>();

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections WHERE " + playerClause("owner", player, values) + " ORDER BY id DESC limit ?,?");
            int next = bindPlayers(statement, 1, values);
            statement.setInt(next, start);
            statement.setInt(next + 1, count);

            return resolveProtections(statement);
        } catch (Exception e) {
            printException(e);
        }

        return protections;
    }

    /**
     * Register a protection
     *
     * @param blockId
     * @param type
     * @param world
     * @param player
     * @param data
     * @param x
     * @param y
     * @param z
     * @return
     */
    @Deprecated
    public Protection registerProtection(int blockId, int type, String world, String player, String data, int x, int y, int z) {
        return registerProtection(blockId, resolveType(type), world, player, data, x, y, z);
    }

    /**
     * Map the protection type stored in the database back to the enum.
     * <p/>
     * The column is a plain number, and a row can hold anything: a database
     * restored from a build with more types, a hand-edited dump, a broken
     * migration. {@code values()[type]} threw ArrayIndexOutOfBoundsException for
     * anything outside the range, which meant a single bad row made the whole
     * table unreadable - resolveProtections() aborts on it, so every protection
     * of the server disappeared at once.
     * <p/>
     * An unknown type is read as PRIVATE: that is the strictest of them, so a
     * row we cannot interpret never ends up more open than it was.
     *
     * @param type the ordinal stored in the database
     * @return the matching type, never null
     */
    private static Protection.Type resolveType(int type) {
        Protection.Type[] values = Protection.Type.values();

        if (type < 0 || type >= values.length) {
            LWC lwc = LWC.getInstance();

            if (lwc != null) {
                lwc.log(ServerLanguage.message("startup.schema.type-unknown", type));
            }

            return Protection.Type.PRIVATE;
        }

        return values[type];
    }

    /**
     * Register a protection
     *
     * @param blockId
     * @param type
     * @param world
     * @param player
     * @param data
     * @param x
     * @param y
     * @param z
     * @return
     */
    public Protection registerProtection(int blockId, Protection.Type type, String world, String player, String data, int x, int y, int z) {
        ProtectionCache cache = LWC.getInstance().getProtectionCache();

        try {
            PreparedStatement statement = prepare("INSERT INTO " + prefix + "protections (blockId, type, world, owner, password, x, y, z, date, last_accessed) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");

            // the owner column holds the UUID for every protection created by a
            // current build; older rows keep the name, and both are matched when
            // reading. Resolving here also covers the API callers that still pass
            // a name in.
            String ownerKey = UUIDRegistry.toStorageKey(player);

            statement.setInt(1, blockId);
            statement.setInt(2, type.ordinal());
            statement.setString(3, world);
            statement.setString(4, ownerKey);
            statement.setString(5, data);
            statement.setInt(6, x);
            statement.setInt(7, y);
            statement.setInt(8, z);
            statement.setString(9, new Timestamp(new Date().getTime()).toString());
            statement.setLong(10, System.currentTimeMillis() / 1000L);

            statement.executeUpdate();

            // We need to create the initial transaction for this protection
            // this transaction is viewable and modifiable during POST_REGISTRATION
            Protection protection = loadProtection(world, x, y, z, true);

            // loadProtection() returns null when the row cannot be read back -
            // and it is read back here, right after the INSERT, so this is
            // exactly the moment a failed load shows up. It used to be
            // dereferenced before the null check on the next line, so the whole
            // registration died with a NullPointerException instead of simply
            // leaving the cache alone.
            if (protection != null) {
                protection.removeCache();
            }

            // if history logging is enabled, create it
            if (LWC.getInstance().isHistoryEnabled() && protection != null) {
                History transaction = protection.createHistoryObject();

                // history rows use the same key as the protection row, so
                // /lwc history and /lwc admin purge agree on who owns what
                transaction.setPlayer(ownerKey);
                transaction.setType(History.Type.TRANSACTION);
                transaction.setStatus(History.Status.ACTIVE);

                // store the player that created the protection
                transaction.addMetaData("creator=" + player);

                // now sync the history object to the database
                transaction.saveNow();
            }

            // Cache it
            if (protection != null) {
                cache.addProtection(protection);
                protectionCount ++;
            }

            // return the newly created protection
            return protection;
        } catch (SQLException e) {
            printException(e);
        }

        return null;
    }

    /**
     * Sync a History object to the database or save a newly created one
     *
     * @param history
     */
    public void saveHistory(History history) {
        try {
            PreparedStatement statement;

            if (history.doesExist()) {
                statement = prepare("UPDATE " + prefix + "history SET protectionId = ?, player = ?, x = ?, y = ?, z = ?, type = ?, status = ?, metadata = ?, timestamp = ? WHERE id = ?");
            } else {
                statement = prepare("INSERT INTO " + prefix + "history (protectionId, player, x, y, z, type, status, metadata, timestamp) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", true);
                history.setTimestamp(System.currentTimeMillis() / 1000L);
            }

            statement.setInt(1, history.getProtectionId());
            statement.setString(2, history.getPlayer());
            statement.setInt(3, history.getX());
            statement.setInt(4, history.getY());
            statement.setInt(5, history.getZ());
            statement.setInt(6, history.getType().ordinal());
            statement.setInt(7, history.getStatus().ordinal());
            statement.setString(8, history.getSafeMetaData());
            statement.setLong(9, history.getTimestamp());

            if (history.doesExist()) {
                statement.setInt(10, history.getId());
            }

            int affectedRows = statement.executeUpdate();

            // set the history id if inserting
            if (!history.doesExist()) {
                if (affectedRows > 0) {
                    ResultSet generatedKeys = statement.getGeneratedKeys();

                    // get the key inserted
                    if (generatedKeys.next()) {
                        history.setId(generatedKeys.getInt(1));
                    }

                    generatedKeys.close();
                }
            }
        } catch (SQLException e) {
            printException(e);
        }
    }

    /**
     * Invalid all history objects for a player
     *
     * @param player
     */
    public void invalidateHistory(String player) {
       try {
           List<String> values = new ArrayList<String>();
           PreparedStatement statement = prepare("UPDATE " + prefix + "history SET status = ? WHERE " + playerClause("player", player, values));
           statement.setInt(1, History.Status.INACTIVE.ordinal());
           bindPlayers(statement, 2, values);

           statement.executeUpdate();
       } catch (SQLException e) {
           printException(e);
       }
    }

    /**
     * Resolve 1 history object from the result set but do not close it
     *
     * @return
     */
    private History resolveHistory(History history, ResultSet set) throws SQLException {
        if (history == null) {
            return null;
        }

        int historyId = set.getInt("id");
        int protectionId = set.getInt("protectionId");
        int x = set.getInt("x");
        int y = set.getInt("y");
        int z = set.getInt("z");
        String player = set.getString("player");
        int type_ord = set.getInt("type");
        int status_ord = set.getInt("status");
        // the metadata column is nullable: a row without any metadata (written
        // before it was added, or by hand) used to throw a NullPointerException
        // out of the whole query, so /lwc history showed nothing at all
        String rawMetadata = set.getString("metadata");
        String[] metadata = rawMetadata == null || rawMetadata.isEmpty() ? new String[0]
                : StringUtil.splitLiteral(rawMetadata, ",");
        long timestamp = set.getLong("timestamp");

        // A history row can outlive the enum it was written with (the type and
        // status columns are ordinals). Reading one with an unknown value used
        // to throw out of the whole query, so /lwc history showed nothing at all.
        History.Type[] types = History.Type.values();
        History.Status[] statuses = History.Status.values();

        History.Type type = type_ord >= 0 && type_ord < types.length ? types[type_ord] : History.Type.TRANSACTION;
        History.Status status = status_ord >= 0 && status_ord < statuses.length ? statuses[status_ord] : History.Status.INACTIVE;

        history.setId(historyId);
        history.setProtectionId(protectionId);
        history.setType(type);
        history.setPlayer(player);
        history.setX(x);
        history.setY(y);
        history.setZ(z);
        history.setStatus(status);
        history.setMetaData(metadata);
        history.setTimestamp(timestamp);

        // every setter above marked the object as changed. Reading a row is not
        // a change: without this, checkAndSaveHistory() issued an UPDATE for
        // every history row it displayed, on every interaction.
        history.markClean();

        return history;
    }

    /**
     * Load all of the History objects for a given protection
     *
     * @param protection
     * @return
     */
    public List<History> loadHistory(Protection protection) {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history WHERE protectionId = ? ORDER BY id DESC");
            statement.setInt(1, protection.getId());

            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(protection.createHistoryObject(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Load all protection history that the given player created
     *
     * @param player
     * @return
     */
    public List<History> loadHistory(Player player) {
        return loadHistory(player.getName());
    }

    /**
     * Load all protection history that the given player created
     *
     * @param player
     * @return
     */
    public List<History> loadHistory(String player) {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history WHERE " + playerClause("player", player, values) + " ORDER BY id DESC");
            bindPlayers(statement, 1, values);

            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(new History(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Load all protection history that has the given history id
     *
     * @param historyId
     * @return
     */
    public History loadHistory(int historyId) {
        if (!LWC.getInstance().isHistoryEnabled()) {
            return null;
        }

        try {
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history WHERE id = ?");
            statement.setInt(1, historyId);

            ResultSet set = statement.executeQuery();

            if (set.next()) {
                History history = resolveHistory(new History(), set);

                set.close();
                return history;
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return null;
    }

    /**
     * Load all protection history that the given player created for a given page, getting count history items.
     *
     * @param player
     * @param start
     * @param count
     * @return
     */
    public List<History> loadHistory(Player player, int start, int count) {
        return loadHistory(player.getName(), start, count);
    }

    /**
     * Load all protection history that the given player created for a given page, getting count history items.
     *
     * @param player
     * @param start
     * @param count
     * @return
     */
    public List<History> loadHistory(String player, int start, int count) {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history WHERE " + playerClause("player", player, values) + " ORDER BY id DESC LIMIT ?,?");
            int next = bindPlayers(statement, 1, values);
            statement.setInt(next, start);
            statement.setInt(next + 1, count);

            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(new History(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Load all protection history
     *
     * @return
     */
    public List<History> loadHistory() {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history ORDER BY id DESC");
            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(new History(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Load all protection history for the given status
     *
     * @return
     */
    public List<History> loadHistory(History.Status status) {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history WHERE status = ? ORDER BY id DESC");
            statement.setInt(1, status.ordinal());
            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(new History(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Load all of the history at the given location
     *
     * @param x
     * @param y
     * @param z
     * @return
     */
    public List<History> loadHistory(int x, int y, int z) {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history WHERE x = ? AND y = ? AND z = ?");
            statement.setInt(1, x);
            statement.setInt(2, y);
            statement.setInt(3, z);

            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(new History(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Load all of the history at the given location
     *
     * @param player
     * @param x
     * @param y
     * @param z
     * @return
     */
    public List<History> loadHistory(String player, int x, int y, int z) {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            List<String> values = new ArrayList<String>();
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history WHERE " + playerClause("player", player, values) + " AND x = ? AND y = ? AND z = ?");
            int next = bindPlayers(statement, 1, values);
            statement.setInt(next, x);
            statement.setInt(next + 1, y);
            statement.setInt(next + 2, z);

            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(new History(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Load all protection history
     *
     * @return
     */
    public List<History> loadHistory(int start, int count) {
        List<History> temp = new ArrayList<History>();

        if (!LWC.getInstance().isHistoryEnabled()) {
            return temp;
        }

        try {
            PreparedStatement statement = prepare("SELECT * FROM " + prefix + "history ORDER BY id DESC LIMIT ?,?");
            statement.setInt(1, start);
            statement.setInt(2, count);

            ResultSet set = statement.executeQuery();

            while (set.next()) {
                History history = resolveHistory(new History(), set);

                if (history != null) {
                    // seems ok
                    temp.add(history);
                }
            }

            set.close();
        } catch (SQLException e) {
            printException(e);
        }

        return temp;
    }

    /**
     * Save a protection to the database
     *
     * @param protection
     */
    public void saveProtection(Protection protection) {
        try {
            PreparedStatement statement = prepare("REPLACE INTO " + prefix + "protections (id, type, blockId, world, data, owner, password, x, y, z, date, last_accessed, entity) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)");

            statement.setInt(1, protection.getId());
            statement.setInt(2, protection.getType().ordinal());
            statement.setInt(3, protection.getBlockId());
            statement.setString(4, protection.getWorld());
            statement.setString(5, protection.getData().toJSONString());
            statement.setString(6, protection.getOwner());
            statement.setString(7, protection.getPassword());
            statement.setInt(8, protection.getX());
            statement.setInt(9, protection.getY());
            statement.setInt(10, protection.getZ());
            statement.setString(11, protection.getCreation());
            statement.setLong(12, protection.getLastAccessed());
            statement.setString(13, protection.getEntity());

            statement.executeUpdate();
        } catch (SQLException e) {
            printException(e);
        }
    }

    /**
     * Free a chest from protection
     *
     * @param protectionId the protection Id
     */
    public void removeProtection(int protectionId) {
        try {
            PreparedStatement statement = prepare("DELETE FROM " + prefix + "protections WHERE id = ?");
            statement.setInt(1, protectionId);

            int affected = statement.executeUpdate();

            if (affected >= 1) {
                decrementProtectionCount(affected);
            }
        } catch (SQLException e) {
            printException(e);
        }

        // removeProtectionHistory(protectionId);
    }

    public void removeProtectionHistory(int protectionId) {
        try {
            PreparedStatement statement = prepare("DELETE FROM " + prefix + "history WHERE protectionId = ?");
            statement.setInt(1, protectionId);

            statement.executeUpdate();
        } catch (SQLException e) {
            printException(e);
        }
    }

    public void removeHistory(int historyId) {
        try {
            PreparedStatement statement = prepare("DELETE FROM " + prefix + "history WHERE id = ?");
            statement.setInt(1, historyId);

            statement.executeUpdate();
        } catch (SQLException e) {
            printException(e);
        }
    }

    /**
     * Remove **<b>ALL</b>** all of the protections registered by LWC
     */
    public void removeAllProtections() {
        if (connection == null) {
            // /lwc admin clear right after a dispose(): the dereference below
            // threw an NPE out of the command
            log(ServerLanguage.message("database.not-connected.remove-all"));
            return;
        }

        Statement statement = null;

        try {
            statement = connection.createStatement();

            // Same bookkeeping as the other bulk removals: the history rows of
            // a protection that no longer exists must not stay ACTIVE, or
            // /lwc history keeps listing transactions for locks that are gone
            // (and every one of them is reported as still in place).
            statement.executeUpdate("UPDATE " + prefix + "history SET status = "
                    + History.Status.INACTIVE.ordinal() + " WHERE status = "
                    + History.Status.ACTIVE.ordinal());

            statement.executeUpdate("DELETE FROM " + prefix + "protections");
            protectionCount = 0;
        } catch (SQLException e) {
            printException(e);
        } finally {
            // closed on the happy path only before: a failing DELETE (a lost
            // connection) left the statement open
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }

        // every protection is gone, so every cached count is wrong
        invalidateLimitCounts();
    }

    /**
     * Remove every access right of every protection, as a request the caller can
     * run off the main thread.
     * <p/>
     * <code>/lwc admin clear rights</code> used to walk the whole protections
     * table with {@link #loadProtections()} and then call
     * <code>Protection#saveNow()</code> per row, on the main thread. That is a
     * full table scan plus one UPDATE (with a REPLACE, so a full row write) per
     * protection: on a server with a few thousand protections the command froze
     * every tick for many seconds, past the server watchdog timeout.
     * <p/>
     * Only the <code>data</code> column is touched, and only its
     * <code>rights</code> entry is cleared: the flags (and anything else stored
     * there) are kept, as is every other column, so a protection with no flags
     * is not rewritten at all.
     *
     * @return the number of protections that had rights removed, or -1 when the
     *         statement could not be prepared or executed at all
     */
    public int clearAllRights() {
        if (connection == null) {
            log(ServerLanguage.message("database.not-connected.remove-all"));
            return -1;
        }

        final int pageSize = 200;
        int updated = 0;
        int lastId = Integer.MIN_VALUE;
        PreparedStatement update = null;

        try {
            // Read one page, close the cursor, then write that page: MySQL and
            // MariaDB refuse a second query on a connection that is still
            // walking a result set, and SQLite keeps the table locked under the
            // open read cursor.
            update = connection.prepareStatement("UPDATE " + prefix + "protections SET data = ? WHERE id = ?");

            while (true) {
                List<Integer> ids = new ArrayList<Integer>(pageSize);
                List<String> payloads = new ArrayList<String>(pageSize);

                int reached = collectRightsPage(lastId, pageSize, ids, payloads);

                // an empty page means the table has been walked to its end
                if (reached == lastId) {
                    break;
                }

                updated += flushRights(update, ids, payloads);

                lastId = reached;
            }
        } catch (SQLException e) {
            printException(e);
            return -1;
        } finally {
            closeQuietly(update);
        }

        return updated;
    }

    /**
     * Read one page of protections and prepare the replacement data column for
     * every one of them that still has rights.
     *
     * @param afterId  the id the previous page ended on
     * @param limit    the page size
     * @param ids      receives the id of every row that has to be written
     * @param payloads receives the new data column of that row
     * @return the id of the last row the page contained, {@code afterId} when the
     *         table has no rows after it
     * @throws SQLException when the page could not be read
     */
    private int collectRightsPage(int afterId, int limit, List<Integer> ids, List<String> payloads) throws SQLException {
        PreparedStatement read = connection.prepareStatement("SELECT id, data FROM " + prefix
                + "protections WHERE id > ? ORDER BY id ASC LIMIT ?");

        int reached = afterId;

        try {
            read.setInt(1, afterId);
            read.setInt(2, limit);

            ResultSet result = read.executeQuery();

            try {
                while (result.next()) {
                    int id = result.getInt("id");
                    reached = id;

                    String existing = result.getString("data");

                    // a row with no data at all has no rights in it either
                    if (existing == null || existing.trim().isEmpty()) {
                        continue;
                    }

                    JSONObject data = new JSONObject();

                    try {
                        Object root = jsonParser.parse(existing);

                        if (root instanceof JSONObject) {
                            data.putAll((JSONObject) root);
                        }
                    } catch (Exception e) {
                        // an unreadable column has no rights that could be read,
                        // and rewriting it would destroy whatever it holds
                        continue;
                    }

                    Object rights = data.get("rights");

                    if (rights == null) {
                        // nothing to do; write nothing
                        continue;
                    }

                    if (rights instanceof JSONArray && ((JSONArray) rights).isEmpty()) {
                        continue;
                    }

                    data.put("rights", new JSONArray());

                    ids.add(id);
                    payloads.add(data.toJSONString());
                }
            } finally {
                result.close();
            }
        } finally {
            closeQuietly(read);
        }

        return reached;
    }

    /**
     * Write one batch of cleared rights.
     *
     * @param update   the prepared UPDATE
     * @param ids      the protection ids
     * @param payloads the new data column of each of them
     * @return how many rows the database reported as updated
     */
    private int flushRights(PreparedStatement update, List<Integer> ids, List<String> payloads) {
        int updated = 0;

        for (int i = 0; i < ids.size(); i++) {
            try {
                update.setString(1, payloads.get(i));
                update.setInt(2, ids.get(i));
                updated += update.executeUpdate();
            } catch (SQLException e) {
                // one row that cannot be written is not a reason to leave every
                // other protection with its rights
                printException(e);
            }
        }

        return updated;
    }

    /**
     * Close a statement, ignoring a driver that fails to do so.
     *
     * @param statement the statement, may be null
     */
    private void closeQuietly(Statement statement) {
        if (statement == null) {
            return;
        }

        try {
            statement.close();
        } catch (SQLException e) {
            printException(e);
        }
    }

    /**
     * Attempt to create an index on the table
     *
     * @param table
     * @param indexName
     * @param columns
     */
    private void createIndex(String table, String indexName, String columns) {
        Statement statement = null;

        try {
            statement = connection.createStatement();
            // MySQL/MariaDB gained "CREATE INDEX IF NOT EXISTS" only in 8.0.29/10.5,
            // so the version check is kept for SQLite only and a duplicate index on
            // an older server is caught by the catch below
            statement.executeUpdate("CREATE INDEX" + (currentType == Type.SQLite ? " IF NOT EXISTS" : "") + " " + indexName + " ON " + prefix + table + " (" + columns + ")");
        } catch (Exception e) {
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }
    }

    /**
     * Attempt to create an index on the table
     *
     * @param indexName
     */
    private void dropIndex(String table, String indexName) {
        Statement statement = null;

        try {
            statement = connection.createStatement();

            if (currentType == Type.SQLite) {
                statement.executeUpdate("DROP INDEX IF EXISTS " + indexName);
            } else {
                statement.executeUpdate("DROP INDEX " + indexName + " ON " + prefix + table);
            }
        } catch (Exception e) {
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }
    }

    /**
     * Does this database already hold LWC tables (under the configured prefix)?
     * <p/>
     * Used to tell "there is nothing to migrate, create the schema" apart from
     * "an upgrade step was rejected". A fresh install has no tables at all, and
     * every migration probe then fails - which must not be read as a failed
     * migration, or the CREATE TABLE below never runs and the plugin disables
     * itself with "no such table: lwc_internal".
     * <p/>
     * Only trusted when the connection is alive: if it is not, the answer is
     * "existing", i.e. nothing is created on a database we cannot talk to.
     *
     * @return TRUE if a table with the configured prefix already exists
     */
    private boolean hasExistingTables() {
        if (connection == null) {
            return true;
        }

        // "internal" is the table every LWC 4.x database has (it stores the
        // schema version); it is created here and never dropped by a migration
        for (String table : new String[]{"internal", "protections", "history"}) {
            Statement statement = null;

            try {
                statement = connection.createStatement();
                statement.executeQuery("SELECT COUNT(*) FROM " + prefix + table);
                return true;
            } catch (SQLException e) {
                // this one is not there, try the next
            } catch (RuntimeException e) {
                // a driver that refuses the statement: keep looking
            } finally {
                if (statement != null) {
                    try {
                        statement.close();
                    } catch (SQLException e) {
                    }
                }
            }
        }

        // Nothing under the prefix. A pre-4.0 install was renamed by 3.02, which
        // runs before this check, so its tables are found above - there is nothing
        // left to look for without the prefix.
        return false;
    }

    /**
     * Rename a table, ignoring a source table that does not exist.
     *
     * @param table   the current name
     * @param newName the name to give it
     * @return TRUE only if the table exists and could not be renamed
     */
    private boolean renameIfExists(String table, String newName) {
        if (isTableMissing(table)) {
            return false;
        }

        return renameTable(table, newName);
    }

    /**
     * @param table the (unprefixed) table name
     * @return TRUE if the table does not exist
     */
    private boolean isTableMissing(String table) {
        if (connection == null) {
            return false;
        }

        Statement statement = null;

        try {
            statement = connection.createStatement();
            statement.executeQuery("SELECT COUNT(*) FROM " + table);
            return false;
        } catch (Exception e) {
            return true;
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }
    }

    /**
     * 3.01, reporting whether a step it tried to apply was rejected.
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate301() {
        // check limits table
        //
        // Only LWC 3.x has it, and only until this step has run: a database
        // whose version row is old but whose limits table is gone (a converted
        // install, a restored dump) has nothing to convert. That used to be
        // reported as a failed step, and load() then refused to create the
        // schema of a perfectly readable database.
        if (isTableMissing("limits")) {
            return false;
        }

        // Convert limits
        //
        // The rows can only be written to the limits.yml of a loaded module: if
        // one is not there, converting the table anyway would DROP it and lose
        // every 3.x limit, so this stays a failure. What must not happen is the
        // conversion throwing out of load(): that left the rest of the schema
        // steps unapplied.
        LWC lwc = LWC.getInstance();
        Module rawModule = lwc == null ? null : lwc.getModuleLoader().getModule(LimitsModule.class);

        if (rawModule == null) {
            log(ServerLanguage.message("startup.schema.legacy.limits.module-missing"));
            return true;
        }

        if (!(rawModule instanceof LimitsModule)) {
            log(ServerLanguage.message("startup.schema.legacy.limits.not-module"));
            return true;
        }

        LimitsModule limits = (LimitsModule) rawModule;

        // limits.yml is loaded without extraction: on a server that does not
        // have the file (the 3.x limits were never used, or an admin deleted it)
        // there is nowhere to write the converted values. Converting the table
        // anyway would DROP it and lose every limit, so the table is left alone -
        // but that is not a failed migration either: the CREATE TABLE below does
        // not depend on it, and answering "failed" disabled LWC on a database
        // that is perfectly fine.
        if (!limits.hasConfiguration()) {
            log(ServerLanguage.message("startup.schema.legacy.limits.no-config"));
            return false;
        }

        log(ServerLanguage.message("startup.schema.legacy.limits.migrating"));

        // start going through the database
        PreparedStatement statement = prepare("SELECT * FROM limits");
        ResultSet result = null;

        try {
            result = statement.executeQuery();

            while (result.next()) {
                int type = result.getInt("type");
                int amount = result.getInt("amount");
                String entity = result.getString("entity");

                switch (type) {
                    // Global
                    case 2:
                        limits.set("master.type", "default");
                        limits.set("master.limit", amount);
                        break;

                    // Group
                    case 0:
                        limits.set("groups." + entity + ".type", "default");
                        limits.set("groups." + entity + ".limit", amount);
                        break;

                    // Player
                    case 1:
                        limits.set("players." + entity + ".type", "default");
                        limits.set("players." + entity + ".limit", amount);
                        break;
                }
            }
        } catch (SQLException e) {
            // printException() rethrows, and this step has to answer instead
            log(ServerLanguage.message("startup.schema.legacy.limits.failed", e));
            return true;
        } catch (RuntimeException e) {
            // a conversion that threw (module notification failing, yaml write
            // refused, ...) used to escape load() and leave the schema
            // half-migrated; it is a failed step like any other
            log(ServerLanguage.message("startup.schema.legacy.limits.failed", e));
            return true;
        } finally {
            // this runs once, at startup, on the live connection
            if (result != null) {
                try {
                    result.close();
                } catch (SQLException e) {
                }
            }
        }

        limits.save();
        dropTable("limits");

        return false;
    }

    /**
     * 3.02, reporting whether a step it tried to apply was rejected.
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate302() {
        if (prefix == null || prefix.length() == 0) {
            // Nothing to rename: without a prefix the LWC3 names are already the
            // names every query in this class uses. Reporting a failure here
            // disabled LWC on an upgraded server that simply keeps the default
            // layout.
            return false;
        }

        // check for the table
        Statement statement = null;
        try {
            statement = connection.createStatement();
            statement.execute("SELECT id FROM " + prefix + "protections limit 1");
        } catch (SQLException e) {
            // The table does not exist, let's go ahead and rename all of the tables
            //
            // A rename that fails leaves the "protections" table where the old
            // build put it, and every statement of this class then reads
            // "<prefix>protections" - which does not exist. That has to be
            // reported instead of starting up with an empty server.
            boolean failed = false;

            // A missing source table is not a failure: a fresh database simply
            // has no LWC3 tables to convert, and reporting that as a failed
            // migration suppressed the CREATE TABLE for the whole install.
            failed |= renameIfExists("protections", prefix + "protections");
            failed |= renameIfExists("rights", prefix + "rights");
            failed |= renameIfExists("menu_styles", prefix + "menu_styles");

            if (failed) {
                log(ServerLanguage.message("startup.schema.legacy.rename-failed", prefix));
                return true;
            }
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }

        return false;
    }

    /**
     * 3.30, reporting whether a step it tried to apply was rejected.
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate330() {
        // No protections table means the 3.02 rename above did not run (a fresh
        // database, or an install whose tables never had the LWC3 names): the
        // CREATE TABLE below builds it with this column already, and an ALTER on
        // a table that does not exist can only fail.
        if (isTableMissing(prefix + "protections")) {
            return false;
        }

        Statement statement = null;
        try {
            statement = connection.createStatement();
            statement.execute("SELECT last_accessed FROM " + prefix + "protections LIMIT 1");
        } catch (SQLException e) {
            String rejected = addColumnForStep(prefix + "protections", "last_accessed", "INTEGER");

            if (rejected != null) {
                // an ALTER that failed means the column still is not there
                log(ServerLanguage.message("startup.schema.column.failed", prefix + "protections", "last_accessed", rejected));

                return true;
            }
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }

        return false;
    }

    /**
     * 4.0.0 update 1, reporting whether a step it tried to apply was rejected.
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate400_1() {
        Statement statement = null;
        try {
            statement = connection.createStatement();
            statement.execute("SELECT rights FROM " + prefix + "protections LIMIT 1");
        } catch (SQLException e) {
            String rejected = addColumnForStep(prefix + "protections", "rights", "TEXT");

            if (rejected != null) {
                log(ServerLanguage.message("startup.schema.column.failed", prefix + "protections", "rights", rejected));

                return true;
            }
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }

        return false;
    }

    /**
     * 4.0.0, update 2 - convert the LWC3 <code>rights</code> table.
     * <p/>
     * Returns whether a step it tried to apply was rejected, like every other
     * migration: the old signature was void and the body swallowed every
     * RuntimeException, so a conversion that failed half way left the
     * <code>rights</code> table in place, <code>doUpdate400_4()</code> then
     * dropped the <code>rights</code> column it may have just added, and the
     * schema version moved on regardless. Nothing was ever reported.
     * <p/>
     * The protections are read inside the same loop with a plain SELECT instead
     * of {@code loadProtection()}: that call goes through the cached statements
     * of this class, and re-executing one of them closes the ResultSet this
     * method is walking (see {@code Database.prepareUncached()}).
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate400_2() {
        Statement statement = null;

        try {
            statement = connection.createStatement();
            statement.execute("SELECT id FROM " + prefix + "rights LIMIT 1");
        } catch (SQLException e) {
            // The table is not there, so there is nothing to convert. That is the
            // normal answer for every database that never ran LWC 3.x.
            return false;
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }

        log(ServerLanguage.message("startup.schema.legacy.rights.migrating"));

        // The rows are grouped by protection (ORDER BY chest) and written to the
        // JSON "data" column of the protection rows it is walking - deliberately
        // not through the protection load/save path: those go through the
        // cached statements (re-executing one closes this ResultSet) and through
        // the protection cache, i.e. they fill LWC's cache with objects that are
        // still being converted.
        Statement stmt = null;
        ResultSet set = null;

        try {
            stmt = connection.createStatement();
            set = stmt.executeQuery("SELECT chest, entity, rights, type FROM " + prefix + "rights ORDER BY chest");

            PreparedStatement update = connection.prepareStatement("UPDATE " + prefix + "protections SET data = ? WHERE id = ?");

            try {
                int lastId = Integer.MIN_VALUE;
                List<Permission> converted = new ArrayList<Permission>();

                while (set.next()) {
                    int protectionId = set.getInt("chest");

                    // the rows of one protection arrive together: write them once
                    // they are complete
                    if (protectionId != lastId) {
                        if (lastId != Integer.MIN_VALUE) {
                            writeConvertedRights(update, lastId, converted);
                        }

                        lastId = protectionId;
                        converted = new ArrayList<Permission>();
                    }

                    String entity = set.getString("entity");

                    // a row without an entity is not an access right
                    if (entity == null || entity.trim().isEmpty()) {
                        continue;
                    }

                    Permission.Access access = accessFromLwc3(set.getInt("rights"));

                    // an explicit "no access" row from 3.x is not a grant:
                    // converting it would either add a right that grants nothing
                    // (harmless) or, read as a plain ordinal, a level that does
                    if (access == null) {
                        continue;
                    }

                    converted.add(new Permission(entity, Permission.typeAt(set.getInt("type")), access));
                }

                if (lastId != Integer.MIN_VALUE) {
                    writeConvertedRights(update, lastId, converted);
                }
            } finally {
                try {
                    update.close();
                } catch (SQLException e) {
                }
            }
        } catch (SQLException e) {
            // printException() rethrows; this runs during startup and has to
            // answer instead. The rights table is left alone, so the next start
            // converts it again.
            log(ServerLanguage.message("startup.schema.legacy.rights.failed", e.getMessage()));
            return true;
        } catch (RuntimeException e) {
            // a bad rights value, an unreadable row: same answer, and the same
            // retry on the next start
            log(ServerLanguage.message("startup.schema.legacy.rights.failed", e));
            return true;
        } finally {
            if (set != null) {
                try {
                    set.close();
                } catch (SQLException e) {
                }
            }

            if (stmt != null) {
                try {
                    stmt.close();
                } catch (SQLException e) {
                }
            }
        }

        // every row was converted: a table that cannot be dropped is a failed
        // step, and the next start converts the same rows again
        if (dropTable(prefix + "rights")) {
            log(ServerLanguage.message("startup.schema.legacy.rights.undropped"));
            return true;
        }

        return false;
    }

    /**
     * Map an LWC3 rights value to the LWC4 access level.
     * <p/>
     * The two numbering schemes are not the same, and the columns were copied
     * over as if they were. LWC 3 stored
     * {@code AccessRight.RIGHT_NOACCESS = -1}, {@code RIGHT_PLAYER = 0} and
     * {@code RIGHT_ADMIN = 1}; LWC 4's enum is {@code NONE = 0}, {@code PLAYER
     * = 1}, {@code ADMIN = 2}. Reading the old number as the new ordinal
     * therefore moved every right one level down - a converted player lost
     * access ("converted rights from LWC 3 were not able to access
     * protections"), a converted admin became a player - and the -1 of a
     * revoked row fell out of the enum range, where {@code accessAt()} answers
     * PLAYER: a row that denied access ended up granting it.
     *
     * @param rights the value in the LWC3 rights table
     * @return the matching access level, or null for a "no access" row
     */
    static Permission.Access accessFromLwc3(int rights) {
        switch (rights) {
            // AccessRight.RIGHT_NOACCESS
            case -1:
                return null;
            // AccessRight.RIGHT_PLAYER
            case 0:
                return Permission.Access.PLAYER;
            // AccessRight.RIGHT_ADMIN
            case 1:
                return Permission.Access.ADMIN;
            default:
                // a value neither build writes: a damaged row. Keep it out of
                // the enum lookup, which would hand back a level it does not
                // actually carry.
                return null;
        }
    }

    /**
     * Add the rights of one converted LWC3 row set to the protection row.
     * <p/>
     * The JSON column is read and rewritten in place, so the flags of the
     * protection (and anything else stored in it) are kept: only "rights" is
     * replaced. A protection that no longer exists is skipped - the rights table
     * keeps rows of deleted protections, and that is not an error.
     *
     * @param update       the statement writing the data column
     * @param protectionId the protection the rights belong to
     * @param permissions  the rights of that protection, already converted
     * @throws SQLException when the write fails
     */
    private void writeConvertedRights(PreparedStatement update, int protectionId, List<Permission> permissions) throws SQLException {
        if (permissions.isEmpty()) {
            return;
        }

        JSONObject data = new JSONObject();
        PreparedStatement read = connection.prepareStatement("SELECT data FROM " + prefix + "protections WHERE id = ?");

        try {
            read.setInt(1, protectionId);

            ResultSet current = read.executeQuery();

            try {
                if (!current.next()) {
                    return;
                }

                String existing = current.getString("data");

                if (existing != null && !existing.trim().isEmpty()) {
                    try {
                        Object root = jsonParser.parse(existing);

                        if (root instanceof JSONObject) {
                            // keep the flags (and whatever else the row carries)
                            data.putAll((JSONObject) root);
                        }
                    } catch (Exception e) {
                        // an unreadable column is replaced, not appended to
                    }
                }
            } finally {
                current.close();
            }
        } finally {
            read.close();
        }

        JSONArray rights = new JSONArray();

        for (Permission permission : permissions) {
            rights.add(permission.encodeToJSON());
        }

        data.put("rights", rights);

        update.setString(1, data.toJSONString());
        update.setInt(2, protectionId);
        update.executeUpdate();
    }

    /**
     * 4.0.0 update 4, reporting whether a step it tried to apply was rejected.
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate400_4() {
        Statement statement = null;
        try {
            statement = connection.createStatement();
            statement.execute("SELECT data FROM " + prefix + "protections LIMIT 1");
        } catch (SQLException e) {
            dropColumn(prefix + "protections", "rights");

            String rejected = addColumnForStep(prefix + "protections", "data", "TEXT");

            if (rejected != null) {
                log(ServerLanguage.message("startup.schema.column.failed", prefix + "protections", "data", rejected));

                return true;
            }
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }

        return false;
    }

    /**
     * 4.0.0 update 5, reporting whether a step it tried to apply was rejected.
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate400_5() {
        Statement statement = null;
        try {
            statement = connection.createStatement();
            statement.executeQuery("SELECT flags FROM " + prefix + "protections LIMIT 1");

            // Converted on an earlier start, and the column could not be dropped
            // because the engine is too old for ALTER ... DROP COLUMN. The rows
            // are already in the JSON column, so there is nothing left to do.
            if ("1".equals(getInternal(LEGACY_FLAGS_CONVERTED))) {
                return false;
            }

            // The flags column is still there ..!
            // instead of looping through every protection, let's do this a better way
            PreparedStatement pStatement = prepare("SELECT * FROM " + prefix + "protections WHERE flags = 8"); // exempt

            for (Protection protection : resolveProtections(pStatement)) {
                Flag flag = new Flag(Flag.Type.EXEMPTION);
                protection.addFlag(flag);
                protection.save();
            }

            pStatement = prepare("SELECT * FROM " + prefix + "protections WHERE flags = 3"); // redstone

            for (Protection protection : resolveProtections(pStatement)) {
                Flag flag = new Flag(Flag.Type.MAGNET);
                protection.addFlag(flag);
                protection.save();
            }

            pStatement = prepare("SELECT * FROM " + prefix + "protections WHERE flags = 2"); // redstone

            for (Protection protection : resolveProtections(pStatement)) {
                Flag flag = new Flag(Flag.Type.REDSTONE);
                protection.addFlag(flag);
                protection.save();
            }

            // The answer used to be a hard-coded TRUE: this step reported
            // "failed" exactly when it had just converted the rows, so every
            // LWC 3.x install that still had the flags column was told its
            // migration failed and load() skipped the CREATE TABLE. What is a
            // failure is a flags column that could not be dropped: the next
            // start then converts the same rows again.
            //
            // The reason is logged by the caller before the step is reported as
            // rejected. It used to be swallowed by executeUpdateNoException(),
            // so an admin was pointed at "the message above" that was never
            // printed and there was nothing to act on.
            //
            // The old indexes have to go FIRST. SQLite refuses to drop a column
            // that an index still covers - "error in index in10 after drop
            // column: no such column: flags" - and the index drops were in
            // performMigrationSteps(), which runs after this method and only
            // when databaseVersion is 0. An install whose version had already
            // moved on therefore kept its LWC3 index on flags forever. Dropping
            // them here is idempotent (IF EXISTS) and the same names are dropped
            // there.
            dropIndex("protections", "in1");
            dropIndex("protections", "in6");
            dropIndex("protections", "in7");
            dropIndex("protections", "in10");

            return !removeLegacyFlagsColumn();
        } catch (SQLException e) {
            // the SELECT above failed, so the flags column is not there: this
            // is the "already migrated" case, not a failure
            return false;
        } catch (RuntimeException e) {
            log(ServerLanguage.message("startup.schema.legacy.flags.failed", e));
            return true;
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }
    }

    /**
     * Drop the LWC3 <code>flags</code> column if the engine allows it.
     * <p/>
     * <code>ALTER TABLE ... DROP COLUMN</code> is SQL 2003, but SQLite only
     * learned it in 3.35.0 (2021) and MySQL in 5.6. Every older engine answers
     * <code>near "DROP": syntax error</code>, and the step then reported a
     * failed migration forever - the plugin never started again, although the
     * rows had already been converted and the column simply stayed there. This
     * is not a theoretical case: the SQLite the server ships is loaded from the
     * server's own libraries on many setups, and plenty of those are older than
     * 2021.
     * <p/>
     * Leaving the column behind is harmless. Nothing reads it any more (the
     * rights and flags live in the JSON <code>data</code> column since 4.0),
     * and the <code>INSERT</code> statements name their columns, so an extra
     * integer that defaults to null changes nothing. The step therefore only
     * fails when the column is still there <b>and</b> the engine refused to
     * remove it for a reason other than not knowing the syntax.
     *
     * @return TRUE when the step has to be reported as failed
     */
    private boolean removeLegacyFlagsColumn() {
        String rejected = dropColumnForStep(prefix + "protections", "flags");

        if (rejected == null) {
            return false;
        }

        // the engine does not implement ALTER ... DROP COLUMN at all: the column
        // stays, which is fine, see the javadoc above
        if (isUnsupportedAlter(rejected)) {
            // the rows are converted and the column is dead weight from now on:
            // remember that, or this whole method runs again on every start
            setInternal(LEGACY_FLAGS_CONVERTED, "1");

            log(ServerLanguage.message("startup.schema.legacy.flags.kept"));

            return false;
        }

        log(ServerLanguage.message("startup.schema.legacy.flags.failed", rejected));

        return true;
    }

    /**
     * Is this driver error the engine saying it does not know the syntax?
     * <p/>
     * SQLite before 3.35 answers <code>near "DROP": syntax error</code>; MySQL
     * before 5.6 answers <code>You have an error in your SQL syntax ... near
     * 'DROP COLUMN'</code>. Both are matched on the words rather than on a
     * version number, so a driver that is newer than we know about is not
     * misjudged.
     *
     * @param reason the driver's message
     * @return TRUE if the statement was not understood, rather than refused
     */
    private static boolean isUnsupportedAlter(String reason) {
        if (reason == null) {
            return false;
        }

        String message = reason.toLowerCase(Locale.ROOT);

        if (!message.contains("syntax")) {
            return false;
        }

        // "syntax error" from SQLite, "You have an error in your SQL syntax" from MySQL
        return message.contains("drop") || message.contains("column");
    }

    /**
     * 4.0.0 update 6 (alpha7), reporting whether a step it tried to apply was rejected.
     *
     * @return true if a migration step failed
     */
    private boolean doUpdate400_6() {
        Statement statement = null;
        try {
            statement = connection.createStatement();
            statement.executeQuery("SELECT x FROM " + prefix + "history LIMIT 1");
        } catch (SQLException e) {
            //  add x, y, z
            boolean failed = false;

            // every column is asked separately: the reason a rejected ALTER was
            // swallowed here too, so the "see the message above" line had
            // nothing above it
            for (String column : new String[]{"x", "y", "z"}) {
                String rejected = addColumnForStep(prefix + "history", column, "INTEGER");

                if (rejected != null) {
                    log(ServerLanguage.message("startup.schema.column.failed", prefix + "history", column, rejected));

                    failed = true;
                }
            }

            if (failed) {
                return true;
            }
        } finally {
            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }

        return false;
    }

}
