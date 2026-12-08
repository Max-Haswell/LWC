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
import com.griefcraft.util.Colors;
import com.griefcraft.model.Protection;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import org.bukkit.command.CommandSender;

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

        String toClear = args[1].toLowerCase();

        // the command runs right after a click on a sign; /lwc admin reload
        // database may have disposed the database in between, and the
        // dereference below then threw an NPE out of the command
        if (lwc.getPhysicalDatabase() == null) {
            sender.sendMessage(Colors.Red + "LWC is not connected to a database right now.");
            return;
        }

        if (toClear.equals("protections")) {
            lwc.getPhysicalDatabase().removeAllProtections();

            // The rows are gone, but the protections are still cached: every
            // block kept answering as locked until its cache entry was evicted.
            lwc.getProtectionCache().clear();

            // the bulk DELETE never goes through Protection.remove(), which is
            // the only place that refreshes the count shown by /lwc admin report
            lwc.getPhysicalDatabase().refreshProtectionCount();
        } else if (toClear.equals("rights")) {
            // This branch never existed: the command answered "Removed all
            // protection rights" and did nothing at all - the access lists were
            // untouched, because Protection#removeAllPermissions() was never
            // called from anywhere.
            for (Protection protection : lwc.getPhysicalDatabase().loadProtections()) {
                if (protection == null || protection.getPermissions().isEmpty()) {
                    continue;
                }

                protection.removeAllPermissions();
                protection.saveNow();
            }

            // the cached Protection objects still carry the old access lists
            lwc.getProtectionCache().clear();
        } else {
            // anything else used to produce the message for a key that does not
            // exist, i.e. a blank line
            lwc.sendSimpleUsage(sender, "/lwc admin clear <protections|rights>");
            return;
        }

        lwc.sendLocale(sender, "protection.admin.clear." + toClear);
    }

}