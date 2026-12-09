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

public class AdminPurge extends JavaModule {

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

        if (args.length == 0 || !args[0].equals("purge")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        if (args.length < 2) {
            lwc.sendSimpleUsage(sender, "/lwc admin purge <Players>");
            return;
        }

        // the documented form is "/lwc admin purge <Players> [remove]": the
        // flag can be at the end, after the names. Only args[1] was checked, so
        // "/lwc admin purge bob remove" purged a player literally called
        // "remove" (i.e. nobody) while bob kept his protections.
        int removeIndex = StringUtil.indexOfFlag(args, 1, "remove");
        boolean shouldRemoveBlocks = removeIndex >= 0;

        String players = StringUtil.join(StringUtil.removeIndex(args, removeIndex), 1);

        // names come straight from the command line: split() is a regex, and a
        // name that happens to look like one aborted the whole purge
        for (String toRemove : StringUtil.splitLiteral(players, " ")) {
            // the check lives in LWC as well; keeping it here means the admin
            // gets a message instead of a silent no-op
            if (!LWC.isSafePlayerName(toRemove)) {
                lwc.sendSimpleUsage(sender, "/lwc admin purge <Players>");
                continue;
            }

            // Remove all of them
            lwc.fastRemoveProtectionsByPlayer(sender, toRemove, shouldRemoveBlocks);
            lwc.sendLocale(sender, "protection.admin.purge.finalize", "player", toRemove);
        }

        // reload the cache!
        //
        // fastRemoveProtections() above answers 0 and says so when there is no
        // database, and the same is true here: the purge of a name nobody owns
        // still ran a full precache, and with the handle gone the dereference
        // threw right after the "purged" message had been sent.
        if (LWC.getInstance().getPhysicalDatabase() != null) {
            LWC.getInstance().getPhysicalDatabase().precache();
        }
    }

}