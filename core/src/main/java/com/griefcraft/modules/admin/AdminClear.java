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
import com.griefcraft.util.Colors;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import java.util.Locale;

public class AdminClear extends JavaModule {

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

        if (args.length == 0 || !args[0].equals("clear")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        if (args.length < 2) {
            lwc.sendSimpleUsage(sender, "/lwc admin clear <protections|rights>");
            return;
        }

        String toClear = args[1].toLowerCase(Locale.ROOT);

        // the command runs right after a click on a sign; /lwc admin reload
        // database may have disposed the database in between, and the
        // dereference below then threw an NPE out of the command
        if (lwc.getPhysicalDatabase() == null) {
            sender.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
            return;
        }

        if (toClear.equals("protections")) {
            // Two statements against the whole table, run off the main thread:
            // an admin who issues this on a populated server froze the tick until
            // the DELETE finished. The protections themselves stopped answering
            // as soon as the cache was rebuilt below, so the answer to the sender
            // is sent from the task, not before it.
            final CommandSender answerTo = sender;
            final LWC clearLwc = lwc;

            Bukkit.getScheduler().scheduleAsyncDelayedTask(lwc.getPlugin(), new Runnable() {
                public void run() {
                    if (clearLwc.getPhysicalDatabase() == null) {
                        sendMessageLater(clearLwc, answerTo, Colors.Red + "LWC is not connected to a database right now, nothing was cleared.");
                        return;
                    }

                    clearLwc.getPhysicalDatabase().removeAllProtections();

                    // The rows are gone, but the protections are still cached:
                    // every block kept answering as locked until its cache entry
                    // was evicted.
                    clearLwc.getPhysicalDatabase().clearCache();

                    // the bulk DELETE never goes through Protection.remove(),
                    // which is the only place that refreshes the count shown by
                    // /lwc admin report
                    if (clearLwc.getPhysicalDatabase() != null) {
                        clearLwc.getPhysicalDatabase().refreshProtectionCount();
                    }

                    sendLocaleLater(clearLwc, answerTo, "protection.admin.clear.protections");
                }
            });

            return;
        } else if (toClear.equals("rights")) {
            // This branch never existed: the command answered "Removed all
            // protection rights" and did nothing at all - the access lists were
            // untouched, because Protection#removeAllPermissions() was never
            // called from anywhere.
            //
            // The fix must not repeat the mistake of the "protections" branch
            // above: reading every protection and writing each one back is a full
            // scan plus one UPDATE per row, and it used to run on the main
            // thread. PhysDB#clearAllRights() does the same work on its own
            // statements, and this runs off the main thread.
            final CommandSender answerTo = sender;
            final LWC clearLwc = lwc;

            Bukkit.getScheduler().scheduleAsyncDelayedTask(lwc.getPlugin(), new Runnable() {
                public void run() {
                    if (clearLwc.getPhysicalDatabase() == null) {
                        sendMessageLater(clearLwc, answerTo, Colors.Red + "LWC is not connected to a database right now, nothing was cleared.");
                        return;
                    }

                    int cleared = clearLwc.getPhysicalDatabase().clearAllRights();

                    if (cleared < 0) {
                        sendMessageLater(clearLwc, answerTo, Colors.Red + "The rights could not be cleared, see the server log.");
                        return;
                    }

                    // the cached Protection objects still carry the old access
                    // lists, and the cache is not thread safe
                    clearLwc.getPhysicalDatabase().clearCache();

                    sendLocaleLater(clearLwc, answerTo, "protection.admin.clear.rights");
                }
            });

            return;
        } else {
            // anything else used to produce the message for a key that does not
            // exist, i.e. a blank line
            lwc.sendSimpleUsage(sender, "/lwc admin clear <protections|rights>");
            return;
        }
    }

    /**
     * Send a locale key on the server thread.
     * <p/>
     * The clear commands answer from an asynchronous task, and a chat message
     * sent from there is not safe: the message goes through the locale parser and
     * the event system, both of which are also used by the main thread, and a
     * player can log out between the task being queued and the message being
     * written. The hop also means the answer is sent after the cache rebuild.
     *
     * @param lwc    the plugin instance
     * @param sender who gets the message
     * @param key    the locale key
     */
    private static void sendLocaleLater(LWC lwc, final CommandSender sender, final String key) {
        final LWC messageLwc = lwc;

        Bukkit.getScheduler().scheduleSyncDelayedTask(lwc.getPlugin(), new Runnable() {
            public void run() {
                messageLwc.sendLocale(sender, key);
            }
        });
    }

    /**
     * Send a plain message on the server thread; see
     * {@link #sendLocaleLater(LWC, CommandSender, String)}.
     *
     * @param lwc     the plugin instance
     * @param sender  who gets the message
     * @param message the text, already coloured
     */
    private static void sendMessageLater(LWC lwc, final CommandSender sender, final String message) {
        Bukkit.getScheduler().scheduleSyncDelayedTask(lwc.getPlugin(), new Runnable() {
            public void run() {
                sender.sendMessage(message);
            }
        });
    }

}
