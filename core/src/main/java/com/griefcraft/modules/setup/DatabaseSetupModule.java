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

package com.griefcraft.modules.setup;

import com.griefcraft.lwc.LWC;
import com.griefcraft.migration.DatabaseMigrator;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.sql.Database;
import com.griefcraft.sql.PhysDB;
import com.griefcraft.util.Colors;
import org.bukkit.command.CommandSender;
import java.util.Locale;

public class DatabaseSetupModule extends JavaModule {

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("s", "setup")) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        if (args.length == 0 || !args[0].equals("database")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        if (args.length < 2) {
            lwc.sendSimpleUsage(sender, "/lwc setup database <DatabaseType> [args]");
            return;
        }

        // attempt to match the database
        Database.Type databaseType = Database.Type.matchType(args[1]);

        // the type is assigned only once it is known to be valid: storing a
        // null match first left DefaultType == null behind, and the very next
        // "new PhysDB()" (any /lwc admin reload, a backup, ...) then failed with
        // "Invalid database engine" even though nothing had been converted
        if (databaseType == null) {
            lwc.sendLocale(sender, "lwc.setup.database.invalid");
            return;
        }

        // The handle is null when the startup connection failed: the first
        // thing "/lwc setup database <type>" did then was to dereference it,
        // so the one command that could have fixed a broken setup threw an NPE
        // instead. Without a live handle there is no source engine to convert
        // from, so the engine is only switched by the reload below.
        Database.Type previousType = lwc.getPhysicalDatabase() == null
                ? null : lwc.getPhysicalDatabase().getType();

        if (previousType == null) {
            sender.sendMessage(Colors.Red + "LWC is not connected to a database right now; fix the connection first.");
            return;
        }

        Database.DefaultType = databaseType;

        // The conversion used to run against the handle that reloadDatabase()
        // had just disposed: migrate() called getProtectionCount() on a closed
        // connection, threw, and every "/lwc setup database <type>" answered
        // "conversion failed" no matter what the admin picked - the old data was
        // never copied anywhere. Open the source again with its old engine
        // (its path still comes from the config, which is only rewritten below
        // once the conversion has succeeded).
        lwc.reloadDatabase();

        DatabaseMigrator migrator = new DatabaseMigrator();
        PhysDB fromDatabase = null;

        try {
            fromDatabase = new PhysDB(previousType);
            fromDatabase.markStarted();

            if (!fromDatabase.connect()) {
                lwc.sendLocale(sender, "lwc.setup.database.failure", "type", databaseType.toString());
                Database.DefaultType = previousType;
                lwc.reloadDatabase();
                return;
            }

            fromDatabase.load();
        } catch (Exception e) {
            // the old database cannot be read: nothing may be written to the new
            // one, and LWC has to stay on the data the server actually has
            lwc.log("Could not open the old " + previousType + " database for the conversion: " + e.getMessage());
            lwc.sendLocale(sender, "lwc.setup.database.failure", "type", databaseType.toString());
            Database.DefaultType = previousType;
            lwc.reloadDatabase();
            return;
        }

        // reloadDatabase() above can end without a connection: the new engine is
        // unreachable, or the database it names does not exist yet. migrate()
        // then dereferenced the null target - inside its own catch, so the admin
        // got a stack trace in the log and a plain "conversion failed" instead
        // of being told that the target database is not reachable.
        if (lwc.getPhysicalDatabase() == null) {
            lwc.log("The new " + databaseType + " database could not be opened, the conversion was not attempted.");
            lwc.sendLocale(sender, "lwc.setup.database.failure", "type", databaseType.toString());
            Database.DefaultType = previousType;
            fromDatabase.dispose();
            lwc.reloadDatabase();
            return;
        }

        boolean migrated;

        try {
            migrated = migrator.migrate(fromDatabase, lwc.getPhysicalDatabase());
        } finally {
            // The connection to the old database was never closed: every
            // "/lwc setup database <type>" left one live MySQL connection
            // behind, and a server that converts while the old engine is MySQL
            // could run out of connections. This is the only place that owns it.
            fromDatabase.dispose();
        }

        if (migrated) {
            lwc.sendLocale(sender, "lwc.setup.database.success", "type", databaseType.toString());
        } else {
            // A failed conversion used to keep running on the (empty) new
            // database for the rest of the session: every protection looked
            // gone, while core.yml still named the old adapter, so a restart
            // brought the old data back with no explanation. Go back to the
            // database the server was actually using.
            Database.DefaultType = previousType;
            lwc.reloadDatabase();
            lwc.sendLocale(sender, "lwc.setup.database.failure", "type", databaseType.toString());
            return;
        }

        // Should have succeeded - set the database type to the new one
        lwc.getConfiguration().setProperty("database.adapter", databaseType.toString().toLowerCase(Locale.ROOT));
        lwc.getConfiguration().save();

        // immediately move to the new database
        lwc.reloadDatabase();
    }

}
