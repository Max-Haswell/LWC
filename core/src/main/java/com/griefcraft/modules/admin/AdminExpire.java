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
import com.griefcraft.util.TimeUtil;
import org.bukkit.command.CommandSender;

public class AdminExpire extends JavaModule {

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

        if (args.length == 0 || !args[0].equals("expire")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        if (args.length < 2) {
            lwc.sendSimpleUsage(sender, "/lwc admin expire <time>");
            return;
        }

        // "remove" is documented at the END of the command
        // (/lwc admin expire 2 weeks remove). Only args[1] was inspected, so
        // the documented form parsed "2 weeks remove" - parseTime() skips the
        // word it does not know, which hid the defect - and the block removal
        // never happened. Strip the flag wherever it is.
        int removeIndex = StringUtil.indexOfFlag(args, 1, "remove");
        boolean shouldRemoveBlocks = removeIndex >= 0;

        String[] timeArgs = StringUtil.removeIndex(args, removeIndex);
        String toParse = StringUtil.join(timeArgs, 1);
        long time = TimeUtil.parseTime(toParse);

        // A negative amount is not "expire nothing": the threshold below is
        // now - time, so "-1 day" puts it one day in the FUTURE and every
        // protection in the database matches last_accessed <= threshold.
        // "/lwc admin expire -1 day" therefore wiped every lock on the server,
        // including the ones used a second ago.
        if (time <= 0L) {
            lwc.sendLocale(sender, "protection.admin.expire.invalidtime");
            return;
        }

        // The threshold is a unix timestamp and must stay a long. Narrowing it to
        // int wrapped around for a large amount: "/lwc admin expire 1000 years"
        // produced 271845072 (a 1978 timestamp), so every protection that had
        // never been opened - last_accessed is 0 - matched and was deleted.
        long now = System.currentTimeMillis() / 1000L;
        long threshold = now - time;

        if (time > now) {
            // older than the epoch: nothing can be that old, and a negative bound
            // would simply match nothing (kept explicit so it never turns into a
            // "delete everything" again)
            lwc.sendLocale(sender, "protection.admin.expire.invalidtime");
            return;
        }

        // remove the protections
        int completed = lwc.fastRemoveProtections(sender, "last_accessed <= " + threshold + " AND last_accessed >= 0", shouldRemoveBlocks);

        // reset the cache
        if (completed > 0 && LWC.getInstance().getPhysicalDatabase() != null) {
            LWC.getInstance().getPhysicalDatabase().precache();
        }

        lwc.sendLocale(sender, "protection.admin.expire.removed", "count", completed);

    }

}