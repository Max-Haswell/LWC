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
import com.griefcraft.sql.Database;
import com.griefcraft.sql.PhysDB;
import com.griefcraft.util.Colors;
import com.griefcraft.util.locale.ServerLanguage;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

public class AdminCleanup extends JavaModule {

    /**
     * The amount of protection block gets to batch at once
     */
    static final int BATCH_SIZE = 250;

    /**
     * Is this batch big enough to be checked against the world?
     * <p/>
     * The cleanup loop used to flush when <code>size != BATCH_SIZE</code>, which
     * is true for a full batch as well: everything after the last multiple of
     * {@link #BATCH_SIZE} was never looked at. Comparing with ">=" and then
     * flushing whatever is left after the loop checks every protection.
     *
     * @param size the number of protections collected so far
     * @return true when the batch can be processed right away
     */
    static boolean isFullBatch(int size) {
        return size >= BATCH_SIZE;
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

        if (args.length == 0 || !args[0].equals("cleanup")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        // if we shouldn't output
        boolean silent = false;

        if (args.length > 1 && args[1].equalsIgnoreCase("silent")) {
            silent = true;
        }

        if (lwc.getPhysicalDatabase() == null) {
            sender.sendMessage(com.griefcraft.util.Colors.Red + "LWC is not connected to a database right now.");
            return;
        }

        lwc.sendLocale(sender, "protection.admin.cleanup.start", "count", lwc.getPhysicalDatabase().getProtectionCount());

        // do the work in a separate thread so we don't fully lock the server
        // new Thread(new Admin_Cleanup_Thread(lwc, sender)).start();
        Bukkit.getScheduler().scheduleAsyncDelayedTask(lwc.getPlugin(), new Admin_Cleanup_Thread(lwc, sender, silent));
    }

    /**
     * Check a single batch of protections against the world and collect the
     * ones that have to go.
     * <p/>
     * Extracted from the cleanup loop so that the last (partial) batch can be
     * processed by the same code as the full ones - it used to be dropped.
     *
     * @param lwc         the plugin instance
     * @param sender      who gets the per-protection messages
     * @param silent      do not send the per-protection messages
     * @param protections the batch; must not be modified
     * @param toRemove    receives the ids of the protections that should go
     * @return how many protections in this batch were scheduled for removal
     * @throws Exception if the blocks could not be fetched on the main thread
     */
    private static int checkBatch(final LWC lwc, final CommandSender sender, final boolean silent,
                                  final List<Protection> protections, final List<Integer> toRemove) throws Exception {
        int removed = 0;

        // The world access has to happen on the main thread
        Future<Void> getBlocks = Bukkit.getScheduler().callSyncMethod(lwc.getPlugin(), new Callable<Void>() {
            public Void call() throws Exception {
                for (Protection protection : protections) {
                    protection.getBlock(); // this will cache it also :D
                }

                return null;
            }
        });

        getBlocks.get();

        for (Protection protection : protections) {
            // an entity protection has no block; it must not be cleaned up
            // because of that
            if (protection.isEntityProtection()) {
                continue;
            }

            Block block = protection.getBlock();

            // remove protections not found in the world
            if (block == null || !lwc.isProtectable(block)) {
                toRemove.add(protection.getId());
                removed++;

                if (!silent) {
                    lwc.sendLocale(sender, "protection.admin.cleanup.removednoexist", "protection", protection.toString());
                }
            }
        }

        return removed;
    }

    /**
     * Class that handles cleaning up the LWC database usage: /lwc admin cleanup
     */
    private static class Admin_Cleanup_Thread implements Runnable {

        private LWC lwc;
        private CommandSender sender;
        private boolean silent;

        public Admin_Cleanup_Thread(LWC lwc, CommandSender sender, boolean silent) {
            this.lwc = lwc;
            this.sender = sender;
            this.silent = silent;
        }

        /**
         * Push removal changes to the database
         *
         * @param toRemove
         */
        public void push(List<Integer> toRemove) throws SQLException {
            final StringBuilder builder = new StringBuilder();
            final int total = toRemove.size();
            int count = 0;

            // iterate over the items to remove
            Iterator<Integer> iter = toRemove.iterator();

            // the database prefix
            String prefix = lwc.getPhysicalDatabase().getPrefix();

            // create the statement to use
            Statement statement = lwc.getPhysicalDatabase().getConnection().createStatement();

            try {
                while (iter.hasNext()) {
                    int protectionId = iter.next();

                    if (count % 100000 == 0) {
                        builder.append("DELETE FROM ").append(prefix).append("protections WHERE id IN (").append(protectionId);
                    } else {
                        builder.append(",").append(protectionId);
                    }

                    if (count % 100000 == 99999 || count == (total - 1)) {
                        builder.append(")");
                        statement.executeUpdate(builder.toString());
                        builder.setLength(0);

                        sender.sendMessage(Colors.Green + "REMOVED " + (count + 1) + " / " + total);
                    }

                    count++;
                }
            } finally {
                // it used to be closed after the loop only: a failed UPDATE
                // (server-side timeout, lost connection) threw out of here with
                // the statement still open
                try {
                    statement.close();
                } catch (SQLException e) {
                    System.out.println(ServerLanguage.message("backup.cleanup.close", e.getMessage()));
                }
            }
        }

        public void run() {
            List<Integer> toRemove = new LinkedList<Integer>();
            int removed = 0;
            int percentChecked = 0;

            // its own connection for the streaming read; it has to be closed, or
            // every /lwc admin cleanup leaves one behind until the server stops
            PhysDB database = null;
            Statement resultStatement = null;
            ResultSet result = null;

            try {
                sender.sendMessage(Colors.Red + "Processing cleanup request now in a separate thread");

                // The task is queued: between the check in the command and this
                // thread starting, a "/lwc admin reload database" or a disable can
                // dispose the handle. Every use below is inside this try, which
                // only answered "Exception caught during cleanup: null" and left
                // the run half done.
                if (lwc.getPhysicalDatabase() == null) {
                    sender.sendMessage(Colors.Red + "LWC is not connected to a database right now, nothing was cleaned up.");
                    return;
                }

                // the list of protections work off of. We batch updates to the world
                // so we can more than 20 results/second.
                final List<Protection> protections = new ArrayList<Protection>(BATCH_SIZE);

                // amount of protections
                int totalProtections = lwc.getPhysicalDatabase().getProtectionCount();

                // TODO separate stream logic to somewhere else :)
                // Create a new database connection, we are just reading
                database = new PhysDB();

                // connect() answers "this did not work" and leaves the
                // connection null; the three dereferences right below then threw
                // an NPE, which the catch at the bottom reported as
                // "Exception caught during cleanup: null" - an admin reading
                // that line had no way to know the second connection (the usual
                // reason on MySQL: max_connections, or a server that went away)
                // was what failed. The main handle is checked above for the same
                // reason.
                if (!database.connect()) {
                    sender.sendMessage(Colors.Red + "Could not open a second database connection for the cleanup, nothing was cleaned up.");
                    return;
                }

                database.load();

                resultStatement = database.getConnection().createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);

                if (lwc.getPhysicalDatabase().getType() == Database.Type.MySQL) {
                    resultStatement.setFetchSize(Integer.MIN_VALUE);
                }

                String prefix = lwc.getPhysicalDatabase().getPrefix();
                // entity has to be selected too: otherwise an entity protection
                // (blockId 0, no block behind it) looks like a stale block
                // protection and admin cleanup deletes it. resolveProtection
                // reads the column by name and treats "not there" as null.
                result = resultStatement.executeQuery("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections");
                int checked = 0;

                while (result.next()) {
                    final Protection tprotection = database.resolveProtection(result);

                    // an unreadable row (SQLException inside resolveProtection)
                    // answers null; adding it made checkBatch() dereference it
                    // and the exception aborted the whole cleanup
                    if (tprotection == null) {
                        continue;
                    }

                    protections.add(tprotection);

                    // only work in full batches, but never lose the tail: the
                    // old condition also waited when the batch was full, so the
                    // last partial batch (and with it every protection after
                    // the last multiple of BATCH_SIZE) was silently skipped -
                    // /lwc admin cleanup reported "checked 250 of 300" and left
                    // the stale locks in place
                    if (!isFullBatch(protections.size())) {
                        continue;
                    }

                    int batchRemoved = checkBatch(lwc, sender, silent, protections, toRemove);

                    removed += batchRemoved;
                    checked += protections.size();

                    // percentage dump
                    int percent = (int) ((((double) checked) / totalProtections) * 100);

                    if (percent % 5 == 0 && percentChecked != percent) {
                        percentChecked = percent;
                        sender.sendMessage(Colors.Red + "Cleanup @ " + percent + "% [ " + checked + "/" + totalProtections + " protections ] [ removed " + removed + " protections ]");
                    }

                    // Clear the protection set, we are done with them
                    protections.clear();
                }

                // the last batch is usually smaller than BATCH_SIZE(300
                // protections = one full batch + 50); it has to be checked as
                // well, otherwise those protections are never looked at
                if (!protections.isEmpty()) {
                    removed += checkBatch(lwc, sender, silent, protections, toRemove);
                    checked += protections.size();
                    protections.clear();
                }

                // Stop streaming before touching the database from this thread:
                // with setFetchSize(Integer.MIN_VALUE) the driver is still
                // walking the rows, and the deletes below run on the main
                // connection while this one keeps the cursor open.
                if (result != null) {
                    try {
                        result.close();
                    } catch (SQLException e) {
                        System.out.println(ServerLanguage.message("backup.cleanup.result", e.getMessage()));
                    }

                    result = null;
                }

                if (resultStatement != null) {
                    try {
                        resultStatement.close();
                    } catch (SQLException e) {
                        System.out.println(ServerLanguage.message("backup.cleanup.close", e.getMessage()));
                    }

                    resultStatement = null;
                }

                // flush all of the queries
                push(toRemove);

                // The protections are gone from the database but they are still
                // cached: the block in the world is unprotectable now, yet the
                // cache keeps answering "this is a protection" until it is
                // evicted. Rebuild it, and re-read the protection count - the
                // bulk DELETE above bypasses removeProtection(), which is the
                // only place that keeps that counter in step.
                if (removed > 0) {
                    // This thread is asynchronous while the cache is read and
                    // written by the main thread on every block interaction,
                    // and LRUCache is a plain LinkedHashMap: clearing it here
                    // could corrupt it or throw ConcurrentModificationException
                    // in the middle of a player's click. Do it on the main
                    // thread, and do not report completion before it ran.
                    final LWC cleanupLwc = lwc;

                    Future<?> cacheReset = Bukkit.getScheduler().callSyncMethod(lwc.getPlugin(), new Callable<Object>() {
                        public Object call() {
                            cleanupLwc.getProtectionCache().clear();
                            return null;
                        }
                    });

                    try {
                        cacheReset.get();
                    } catch (Exception e) {
                        System.out.println(ServerLanguage.message("backup.cleanup.cache", e.getMessage()));
                    }

                    lwc.getPhysicalDatabase().refreshProtectionCount();
                }

                sender.sendMessage("Cleanup completed. Removed " + removed + " protections out of " + checked + " checked protections.");
            } catch (Exception e) { // database.connect() throws Exception
                System.out.println(ServerLanguage.message("database.cleanup.failed", e.getMessage()));
            } finally {
                // closed here instead of on the happy path: a world lookup that
                // threw left the streaming cursor open on this connection, and
                // MySQL refuses to serve the next query on a connection that is
                // still streaming
                if (result != null) {
                    try {
                        result.close();
                    } catch (SQLException e) {
                        System.out.println(ServerLanguage.message("backup.cleanup.result", e.getMessage()));
                    }
                }

                if (resultStatement != null) {
                    try {
                        resultStatement.close();
                    } catch (SQLException e) {
                        System.out.println(ServerLanguage.message("backup.cleanup.close", e.getMessage()));
                    }
                }

                if (database != null) {
                    database.dispose();
                }
            }
        }

    }

}