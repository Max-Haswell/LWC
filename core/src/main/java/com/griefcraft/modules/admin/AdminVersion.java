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
import com.griefcraft.lwc.LWCInfo;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.util.Colors;
import com.griefcraft.util.Updater;
import com.griefcraft.util.Version;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;

public class AdminVersion extends JavaModule {

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("a", "admin")) {
            return;
        }

        // final because the fallback path below hands it to an anonymous class
        // (the compiler is set to Java 7, where that capture has to be explicit)
        final LWC lwc = event.getLWC();
        final CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        if (args.length == 0 || !args[0].equals("version")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        final Updater updater = lwc.getPlugin().getUpdater();
        final Version currVersion = LWCInfo.FULL_VERSION;

        // The lookup used to happen right here, i.e. on the main server thread,
        // and it is an HTTP request with a five second connect timeout and a five
        // second read timeout: a server whose host is unreachable or whose DNS
        // hangs froze for up to ten seconds on every "/lwc admin version", with
        // the watchdog warning about a stalled tick in the log afterwards.
        //
        // The startup check already answered this question, so that answer is
        // used when it is there. Before it is (the check runs on a delayed async
        // task) the request is made off the main thread and the answer is sent
        // when it arrives.
        if (updater.hasChecked()) {
            send(lwc, sender, currVersion, updater.getLastKnownLatest());
            return;
        }

        Bukkit.getScheduler().scheduleAsyncDelayedTask(lwc.getPlugin(), new Runnable() {
            public void run() {
                final Version latest = updater.fetchNow();

                // sendLocale() touches the Bukkit API (permissions, the player
                // handle), so the reply goes back to the main thread
                Bukkit.getScheduler().scheduleSyncDelayedTask(lwc.getPlugin(), new Runnable() {
                    public void run() {
                        send(lwc, sender, currVersion, latest);
                    }
                });
            }
        });
    }

    /**
     * Send the version report.
     *
     * @param lwc     the plugin
     * @param sender  who gets it
     * @param current the running build, may be null
     * @param latest  the published release, may be null
     */
    private void send(LWC lwc, CommandSender sender, Version current, Version latest) {
        String pluginColor = Colors.Green;
        String reported = latest == null ? "unknown (update check unavailable)" : latest.toString();

        // FULL_VERSION is filled in by onEnable; a command dispatched before that
        // (or from a reload race) used to throw a NullPointerException here,
        // which the server reported as a bare "Unhandled exception executing
        // command 'cadmin'". Compare only when both sides are known.
        if (current != null && latest != null && latest.newerThan(current)) {
            pluginColor = Colors.Red;
        }

        lwc.sendLocale(sender, "protection.admin.version.finalize", "plugin_color", pluginColor, "plugin_version", lwc.getPlugin().getDescription().getVersion(), "latest_plugin", reported);
    }

}
