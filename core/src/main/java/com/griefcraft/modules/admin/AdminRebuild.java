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
import com.griefcraft.model.History;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.util.Colors;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Rebuild a LWC database re: Feb 15 2012 incident
 */
public class AdminRebuild extends JavaModule {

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

        if (args.length == 0 || !args[0].equals("rebuild")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        if (args.length == 1 || !args[1].equalsIgnoreCase("confirm")) {
            sender.sendMessage("This will attempt to rebuild the entire LWC database from scratch.");
            sender.sendMessage("This WILL repair most of the database, regarding the incident on February 15, 2012. However, please note that old protections may be restored.");
            sender.sendMessage("This may take some time so it is recommended it is ran inside the console.");
            sender.sendMessage(Colors.Red + "Are you sure you would like to go ahead? Use /lwc admin rebuild confirm to confirm.");
        } else if (args[1].equalsIgnoreCase("confirm")) {
            rebuildDatabase(sender);
        }
    }

    /**
     * Attempt to rebuild the database with what we have
     *
     * @param sender
     */
    private void rebuildDatabase(CommandSender sender) {
        LWC lwc = LWC.getInstance();
        sender.sendMessage("Now rebuilding the LWC database.");

        // The rebuild reads and writes the database, and it is run by hand:
        // "/lwc admin reload database" disposes the handle and a failed startup
        // leaves none, and the dereference below threw an NPE out of the
        // command instead of saying that there is nothing to rebuild.
        if (lwc.getPhysicalDatabase() == null) {
            sender.sendMessage("LWC is not connected to a database right now; nothing to rebuild.");
            return;
        }

        // Get all of the currently active history objects
        lwc.getProtectionCache().clear();
        List<History> fullHistory = lwc.getPhysicalDatabase().loadHistory(History.Status.ACTIVE);

        sender.sendMessage("Loaded " + fullHistory.size() + " history objects");

        // Our start time
        long start = System.currentTimeMillis();

        // The amount of protections we created
        int created = 0;

        // The amount of protections we failed to create
        int failed = 0;

        Iterator iter = fullHistory.iterator();
        while (iter.hasNext()) {
            History history = (History) iter.next();

            // Is it active?
            if (history.getProtection() != null) {
                iter.remove();
                continue;
            }

            // Coordinates
            int x = history.getX();
            int y = history.getY();
            int z = history.getZ();

            // Very old history object
            if (x == 0 && y == 0 && z == 0) {
                iter.remove();
                continue;
            }

            // Protection's creator
            String creator = history.getString("creator");

            // getString() answers "" for a row without the key (it never answers
            // null), so the old null check never fired: a history row that lost
            // its creator - removed by hand, written by a build that did not add
            // the metadata, or a shortened metadata column - was rebuilt into a
            // protection owned by the empty string. Nobody could open that chest
            // afterwards, not even the player who built it, and the command
            // reported a success.
            if (!hasUsableCreator(creator)) {
                sender.sendMessage(String.format("Unable to match owner at Id:%d", history.getId()));
                failed ++;
                iter.remove();
                continue;
            }

            // Bruteforce that shit, yo
            Block block = findProtectableBlock(x, y, z);

            if (block == null) {
                sender.sendMessage(String.format("Unable to match block at Id:%d [%d, %d, %d] (this is probably OK)", history.getId(), x, y, z));
                failed ++;
                iter.remove();
                continue;
            }

            // the handle can be gone in the middle of a long rebuild (a reload
            // from another admin, a lost connection) - stop with a message
            // instead of losing the rest to an NPE
            if (lwc.getPhysicalDatabase() == null) {
                sender.sendMessage("LWC lost its database connection; the rebuild stops here.");
                break;
            }

            // Create the protection!
            Protection protection = lwc.getPhysicalDatabase().registerProtection(block.getTypeId(), Protection.Type.PRIVATE,
                    block.getWorld().getName(), creator, "", x, y, z);

            if (protection == null) {
                sender.sendMessage(String.format("Failed to create protection at Id:%d", history.getId()));
                failed ++;
                iter.remove();
                continue;
            }

            // Hell yeah
            created ++;

            // The history row goes LAST, and only once the protection row it was
            // rebuilt from is safely written.
            //
            // history.remove() used to run before protection.saveNow(), and the
            // two are not one transaction. registerProtection() above writes
            // the protection row itself (a plain INSERT, and the in-memory
            // object it returns is not marked modified - a load is not a
            // change - so the saveNow() below is a belt-and-braces re-write
            // rather than a real one).
            // If this order is ever inverted again, a failed re-write of the
            // row - a lost connection halfway through a rebuild of thousands of
            // rows, a lock timeout - would leave the history row deleted while
            // the protection row was not: the protection existed in memory and
            // in the cache, neither it nor its history was in the database, and
            // nothing was left to rebuild it from on the next start. With this
            // order the history row survives until the protection is safely
            // written, and a failure loses at most the booking of one row.
            protection.saveNow();
            history.remove();
            iter.remove();

            // Clean up the cache, we want to conserve as much memory as possible at this time
            lwc.getProtectionCache().clear();
        }

        long runningTime = System.currentTimeMillis() - start;
        int runningTimeSeconds = (int) runningTime / 1000;

        float ratio = conversionRatio(created, failed);
        sender.sendMessage(String.format("LWC rebuild complete (%ds). %.2f%% conversion ratio; %d success and %d failures", runningTimeSeconds, ratio, created, failed));
    }

    /**
     * The percentage of history objects that were turned back into protections.
     * <p/>
     * An active but empty history made the total 0, and 0.0f / 0 is NaN: the
     * command ended with "NaN% conversion ratio" instead of a number - and now
     * that the history list can legitimately be empty (a fresh database) that
     * was the first thing an admin saw.
     *
     * @param created how many protections were created
     * @param failed  how many history objects could not be converted
     * @return the ratio in percent, 0 when nothing was operated on (never NaN)
     */
    static float conversionRatio(int created, int failed) {
        int total = created + failed;

        return total > 0 ? ((float) created / total) * 100 : 0.0f;
    }

    /**
     * Is this history "creator" value usable as the owner of the rebuilt
     * protection?
     * <p/>
     * {@link History#getString(String)} answers an empty string for a row
     * without the key - it never answers null - so the old
     * {@code creator == null} test was dead code: a row that had lost its
     * creator was rebuilt into a protection owned by the empty string. Nobody
     * could open that block afterwards, not even the player who built it, and
     * the command reported the rebuild as a success.
     *
     * @param creator the value read from the history metadata
     * @return TRUE when it can be used as an owner
     */
    static boolean hasUsableCreator(String creator) {
        return creator != null && !creator.trim().isEmpty();
    }

    /**
     * Look for a protectable block in each world. Return the first one found. Starts in the main world.
     *
     * @param x
     * @param y
     * @param z
     * @return
     */
    private Block findProtectableBlock(int x, int y, int z) {
        LWC lwc = LWC.getInstance();
        Server server = Bukkit.getServer();

        // The same coordinates exist in every world, so a history row that only
        // carries x/y/z can match a block in several of them - and the loop below
        // answers with the first match, i.e. with whichever world the server
        // happens to list first. A rebuild could therefore lock a block in the
        // overworld for a chest that was in the nether. The history table has no
        // world column, so there is nothing to match against: the best that can be
        // done is to say that the answer is ambiguous, in the log, instead of
        // letting the admin believe the repaired protection is the original one.
        Block match = null;
        List<String> worlds = new ArrayList<String>();

        for (World world : server.getWorlds()) {
            Block block = world.getBlockAt(x, y, z);

            if (lwc.isProtectable(block)) {
                worlds.add(world.getName());

                if (match == null) {
                    match = block;
                }
            }
        }

        if (worlds.size() > 1) {
            System.out.println("LWC rebuild: " + x + "," + y + "," + z + " is a protectable block in "
                    + worlds + "; using " + worlds.get(0) + " (the history row does not record its world)");
        }

        // Bad news...
        return match;
    }

}