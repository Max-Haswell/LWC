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

package com.griefcraft.modules.admin;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.sql.PhysDB;
import com.griefcraft.util.Colors;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.locale.ServerLanguage;
import org.bukkit.command.CommandSender;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class AdminQuery extends JavaModule {

    /**
     * Close a statement if there is one, ignoring failures.
     *
     * @param statement the statement, may be null
     */
    private static void closeQuietly(Statement statement) {
        if (statement != null) {
            try {
                statement.close();
            } catch (SQLException e) {
                System.out.println(ServerLanguage.message("backup.query.close", e.getMessage()));
            }
        }
    }

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("a", "admin")) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        if (args.length == 0 || (!args[0].equals("query") && !args[0].equals("updateprotections") && !args[0].equals("deleteprotections") && !args[0].equals("selectprotections"))) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        // Raw query
        if (args[0].equals("query")) {
            String query = StringUtil.join(args, 1);

            Statement statement = null;

            try {
                // The handle is null during a reload and after a failed startup.
                // The specific-query branch below has had this check for a
                // while, the raw one did not: "/lwc admin query <sql>" threw an
                // NPE instead of saying the database is gone.
                PhysDB database = lwc.getPhysicalDatabase();

                if (database == null || database.getConnection() == null) {
                    sender.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
                    return;
                }

                statement = database.getConnection().createStatement();
                statement.executeUpdate(query);
                sender.sendMessage(Colors.Green + "Done.");
            } catch (SQLException e) {
                sender.sendMessage(Colors.Red + "Err: " + e.getMessage());
            } finally {
                closeQuietly(statement);
            }
        }

        // Specific query, but the where statement is given
        else {
            String where = StringUtil.join(args, 1);

            // Ensure they don't accidentally do /lwc admin deleteprotections
            // which would delete everything..
            if (where.isEmpty()) {
                sender.sendMessage(Colors.Red + "Unsafe query detected.");
                return;
            }

            // execute the query
            Statement statement = null;

            try {
                PhysDB database = lwc.getPhysicalDatabase();

                // null during a reload and after a failed startup: getConnection()
                // on it was an NPE reported as an internal error
                if (database == null || database.getConnection() == null) {
                    sender.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
                    return;
                }

                statement = database.getConnection().createStatement();

                // choose the statement
                if (args[0].startsWith("update")) {
                    int affected = statement.executeUpdate("UPDATE " + database.getPrefix() + "protections " + where);
                    sender.sendMessage(Colors.Green + "Affected rows: " + affected);

                    // the rows changed behind the cache's back: without this the
                    // player who was just un-owned keeps opening the chest until
                    // the entry is evicted (delete already did this)
                    if (affected > 0) {
                        database.precache();
                    }
                } else if (args[0].startsWith("delete")) {
                    int affected = statement.executeUpdate("DELETE FROM " + database.getPrefix() + "protections WHERE " + where);
                    sender.sendMessage(Colors.Green + "Affected rows: " + affected);
                    database.precache();
                } else if (args[0].startsWith("select")) {
                    ResultSet set = null;

                    try {
                        set = statement.executeQuery("SELECT * FROM " + database.getPrefix() + "protections WHERE " + where);

                        while (set.next()) {
                            Protection protection = database.resolveProtection(set);

                            // resolveProtection() answers null for a row it cannot
                            // read (it catches the SQLException); the dereference
                            // used to end the whole listing with an internal error
                            if (protection == null) {
                                continue;
                            }

                            sender.sendMessage(protection.toString());
                        }
                    } finally {
                        if (set != null) {
                            try {
                                set.close();
                            } catch (SQLException e) {
                                sender.sendMessage(Colors.Red + "Err: " + e.getMessage());
                            }
                        }
                    }
                }
            } catch (SQLException e) {
                sender.sendMessage(Colors.Red + "Err: " + e.getMessage());
            } finally {
                // the statement was never closed here at all, and a failed
                // executeUpdate skipped the close in the branch above: every
                // /lwc admin query leaked one statement on the main connection
                closeQuietly(statement);
            }
        }

    }

}
