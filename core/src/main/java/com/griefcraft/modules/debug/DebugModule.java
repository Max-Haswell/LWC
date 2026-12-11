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

package com.griefcraft.modules.debug;

import com.griefcraft.lwc.LWC;
import com.griefcraft.lwc.LWCInfo;
import com.griefcraft.lwc.MessageParser;
import com.griefcraft.model.Flag;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.scripting.event.LWCReloadEvent;
import com.griefcraft.util.Colors;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import java.util.Locale;

public class DebugModule extends JavaModule {

    /**
     * The value for yes in the locale
     */
    private String yes = null;

    /**
     * The value for no in the locale
     */
    private String no = null;

    @Override
    public void load(LWC lwc) {
        readLocale(lwc);
    }

    /**
     * Re-read the yes/no messages after /lwc reload.
     * <p/>
     * LWC.reload() re-reads the locale files, but load() is not called again for
     * an already loaded module, so a server owner who fixed a translation went on
     * seeing the old answer until the server restarted.
     *
     * @param event the reload event
     */
    @Override
    public void onReload(LWCReloadEvent event) {
        readLocale(LWC.getInstance());
    }

    /**
     * Copy the yes/no messages out of the loaded locale.
     *
     * @param lwc the plugin
     */
    private void readLocale(LWC lwc) {
        // loadLocales() answers without a parser when the locale files cannot be
        // read, and a failed load here aborts the whole module list - debug
        // commands would then be the ones missing from a server that is being
        // debugged exactly because its messages are broken
        MessageParser parser = lwc.getPlugin().getMessageParser();
        yes = parser == null ? null : parser.parseMessage("yes");
        no = parser == null ? null : parser.parseMessage("no");
    }

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("debug")) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();
        event.setCancelled(true);

        if (!(sender instanceof Player)) {
            lwc.sendLocale(sender, "lwc.onlyrealplayers");
            return;
        }

        Player player = (Player) sender;

        player.sendMessage(" ");
        player.sendMessage(Colors.Gray + "LWC: " + LWCInfo.FULL_VERSION);
        player.sendMessage(" ");
        player.sendMessage("Groups => " + lwc.getPermissions().getGroups(player));
        lwc.sendLocale(player, "lwc.debug.standard");
        doPermission(player, "lwc.protect");

        doPlayerPermission(player, "lwc.create.public");
        doPlayerPermission(player, "lwc.create.password");
        doPlayerPermission(player, "lwc.create.private");
        doPlayerPermission(player, "lwc.info");
        doPlayerPermission(player, "lwc.remove");
        doPlayerPermission(player, "lwc.modify");
        doPlayerPermission(player, "lwc.unlock");

        for (Flag.Type type : Flag.Type.values()) {
            doPlayerPermission(player, "lwc.flag." + type.toString().toLowerCase(Locale.ROOT));
        }

        player.sendMessage(" ");
        doPermission(player, "lwc.mod");
        doPermission(player, "lwc.admin");
        player.sendMessage("isMod: " + strval(lwc.isMod(player)));
        player.sendMessage("isAdmin: " + strval(lwc.isAdmin(player)));
    }

    /**
     * @param player
     * @param node
     */
    private void doPermission(Player player, String node) {
        player.sendMessage(node + ": " + strval(LWC.getInstance().hasPermission(player, node)));
    }

    /**
     * @param player
     * @param node
     */
    private void doPlayerPermission(Player player, String node) {
        player.sendMessage(node + ": " + strval(LWC.getInstance().hasPlayerPermission(player, node)));
    }

    /**
     * @param player
     * @param node
     */
    private void doAdminPermission(Player player, String node) {
        player.sendMessage(node + ": " + strval(LWC.getInstance().hasAdminPermission(player, node)));
    }

    /**
     * Convert a boolean to its yes/no equivilent
     *
     * @param bool
     * @return
     */
    private String strval(boolean bool) {
        // parseMessage() answers null for a key the locale does not have, and
        // the debug output then read "lwc.protect: null" - which looks like a
        // permission that could not be resolved rather than a missing
        // translation. Fall back to the plain word.
        String value = bool ? yes : no;

        if (value == null) {
            return bool ? "yes" : "no";
        }

        return value;
    }

}
