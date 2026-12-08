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
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.util.StringUtil;
import org.bukkit.command.CommandSender;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

public class AdminPurgeBanned extends JavaModule {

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

        if (args.length == 0 || !args[0].equals("purgebanned")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        // same as /lwc admin purge: the flag can sit anywhere after the command
        boolean shouldRemoveBlocks = StringUtil.indexOfFlag(args, 1, "remove") >= 0;
        List<String> players = loadBannedPlayers();

        for (String toRemove : players) {
            lwc.fastRemoveProtectionsByPlayer(sender, toRemove, shouldRemoveBlocks);
            lwc.sendLocale(sender, "protection.admin.purge.finalize", "player", toRemove);
        }

        // reload the cache, exactly like /lwc admin purge does: the rows are
        // gone from the database but the protections are still cached, so every
        // banned player's chests kept answering as locked until their cache
        // entries were evicted
        if (!players.isEmpty() && LWC.getInstance().getPhysicalDatabase() != null) {
            LWC.getInstance().getPhysicalDatabase().precache();
        }
    }

    /**
     * Where a server keeps its ban list, in the order it is looked for.
     * <p/>
     * <code>banned-players.txt</code> was removed in 1.7.10 in favour of
     * <code>banned-players.json</code>, so both names and the parent folder are
     * tried; the data folder of the plugin is included because some panels run
     * the JVM from the plugins directory.
     *
     * @return the files to try, most likely first
     */
    private static List<File> banListCandidates() {
        List<File> candidates = new ArrayList<File>();
        String[] names = {"banned-players.json", "banned-players.txt"};
        File[] folders = {
                new File("."),
                new File(".."),
                LWC.getInstance().getPlugin().getDataFolder(),
                LWC.getInstance().getPlugin().getDataFolder().getParentFile(),
        };

        for (File folder : folders) {
            if (folder == null) {
                continue;
            }

            for (String name : names) {
                candidates.add(new File(folder, name));
            }
        }

        return candidates;
    }

    /**
     * Pull the player name out of one line of <code>banned-players.json</code>.
     * <p/>
     * Deliberately tiny and line based: the file is a flat array of objects, one
     * key per line, and the whole point is to not make /lwc admin purgebanned
     * depend on a JSON library being present.
     *
     * @param line one line of the file
     * @return the name, or null when the line carries none
     */
    static String nameFromJsonLine(String line) {
        if (line == null) {
            return null;
        }

        String trimmed = line.trim();

        if (!trimmed.startsWith("\"name\"")) {
            return null;
        }

        int colon = trimmed.indexOf(':');

        if (colon < 0) {
            return null;
        }

        String value = trimmed.substring(colon + 1).trim();

        if (value.endsWith(",")) {
            value = value.substring(0, value.length() - 1).trim();
        }

        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1);
        }

        value = value.trim();

        return value.isEmpty() ? null : value;
    }

    /**
     * Load the list of currently banned players
     *
     * @return
     */
    private List<String> loadBannedPlayers() {
        List<String> banned = new ArrayList<String>();

        // The server's ban list is not in the working directory of the JVM: a
        // server started by a launcher, a service manager or a panel often runs
        // with a different cwd (or the file simply lives next to the jar). The
        // old relative lookup then found nothing at all and /lwc admin
        // purgebanned answered "purged" for every name in an empty list.
        File file = null;

        for (File candidate : banListCandidates()) {
            if (candidate.isFile()) {
                file = candidate;
                break;
            }
        }

        if (file == null) {
            LWC.getInstance().log("Could not find banned-players.txt, /lwc admin purgebanned has nothing to read.");
            return banned;
        }

        BufferedReader reader = null;

        try {
            reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), "UTF-8"));
            String line;

            while ((line = reader.readLine()) != null) {
                // banned-players.json holds one object per banned player
                // ("uuid": ..., "name": ..., "reason": ...). Reading it line by
                // line and taking the left half of every "|" produced no name at
                // all, so the 1.7.10+ format - the current one - purged nobody.
                String fromJson = nameFromJsonLine(line);

                if (fromJson != null) {
                    banned.add(fromJson);
                    continue;
                }

                // banned-players.txt lists one name per line, but servers that were
                // migrated from an older format have a "name|uuid|reason" style line
                if (line.contains("|")) {
                    line = line.split("\\|", 2)[0];
                }

                line = line.trim();

                if (!line.isEmpty() && !line.equals("{") && !line.equals("}") && !line.equals("[" ) && !line.equals("]")) {
                    banned.add(line);
                }
            }
        } catch (Exception e) {
            // A missing or unreadable ban list is not worth a stack trace: the
            // command simply finds nothing to purge.
            LWC.getInstance().log("Could not read banned-players.txt: " + e.getMessage());
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException ignored) {
                }
            }
        }

        return banned;
    }

}