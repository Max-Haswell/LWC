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
import com.griefcraft.sql.PhysDB;
import com.griefcraft.util.Colors;
import com.griefcraft.util.Updater;
import com.griefcraft.util.Version;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * <code>/lwc admin debug</code> - everything needed to tell why LWC is not
 * behaving on a given server, in one place.
 * <p/>
 * Half of the upstream reports are some form of "it does not work" with no
 * version, no settings and no idea which integrations are present. This command
 * is the first thing to ask for, and it is cheap: it only reads state that is
 * already in memory.
 */
public class AdminDebug extends JavaModule {

    /**
     * Plugins whose presence changes how LWC behaves
     */
    private static final String[] INTEGRATIONS = {
            "Vault", "WorldGuard", "WorldEdit", "Towny", "PermissionsEx",
            "bPermissions", "PermissionsBukkit", "Essentials", "iConomy",
            "CreeperHeal", "Showcase", "Heroes", "MobArena"
    };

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

        if (args.length == 0 || !args[0].equals("debug")) {
            return;
        }

        event.setCancelled(true);

        if (!lwc.hasAdminPermission(sender, "lwc.admin.debug")) {
            lwc.sendLocale(sender, "protection.accessdenied");
            return;
        }

        List<String[]> rows = new ArrayList<String[]>();

        // --- versions
        rows.add(new String[]{"LWC", String.valueOf(LWCInfo.FULL_VERSION)});
        rows.add(new String[]{"API", Bukkit.getBukkitVersion() + " (API " + LWC.getApiVersion() + ")"});
        rows.add(new String[]{"Java", System.getProperty("java.version") + " / " + System.getProperty("java.vendor")});

        // --- worlds LWC is switched off in
        List<String> worlds = lwc.getConfiguration().getStringList("protections.disabledWorlds", new ArrayList<String>());
        rows.add(new String[]{"disabled worlds", worlds.isEmpty() ? "none" : join(worlds)});

        // --- the settings people get wrong most often
        rows.add(new String[]{"autoRegister", lwc.getConfiguration().getString("protections.autoRegister", "off")});
        rows.add(new String[]{"denyHoppers", lwc.getConfiguration().getString("protections.denyHoppers", "true")});
        rows.add(new String[]{"denyRedstone", lwc.getConfiguration().getString("protections.denyRedstone", "false")});
        rows.add(new String[]{"useProtectionLimits", lwc.getConfiguration().getString("optional.useProtectionLimits", "true")});
        rows.add(new String[]{"allowOptOut", lwc.getConfiguration().getString("optional.allowOptOut", "true")});
        rows.add(new String[]{"locale", lwc.getConfiguration().getString("core.locale", "en")});
        rows.add(new String[]{"updateNotifier", lwc.getConfiguration().getString("core.updateNotifier", "true")});

        // The switch above only says whether the check is allowed to run; it does
        // not say what came back. On an up-to-date server the console is silent by
        // design, which is indistinguishable from "the check never worked" - so
        // the answer is reported here, where an admin can actually look at it.
        rows.add(new String[]{"update check", describeUpdateCheck(lwc)});
        rows.add(new String[]{"requireLogin", lwc.getConfiguration().getString("optional.requireLogin", "true")});
        rows.add(new String[]{"entityBlocks", "itemframe=" + lwc.getConfiguration().getString("protections.entityBlocks.itemframe", "true")
                + " painting=" + lwc.getConfiguration().getString("protections.entityBlocks.painting", "true")
                + " minecart=" + lwc.getConfiguration().getString("protections.entityBlocks.minecart", "true")});

        // --- engine and data
        PhysDB database = lwc.getPhysicalDatabase();
        rows.add(new String[]{"database", database == null ? "not connected"
                : String.valueOf(database.currentType)});

        if (database != null) {
            try {
                long started = System.currentTimeMillis();
                int count = database.getProtectionCount();
                long elapsed = System.currentTimeMillis() - started;

                rows.add(new String[]{"protections", count + " (count took " + elapsed + " ms)"});
            } catch (Throwable e) {
                rows.add(new String[]{"protections", "query failed: " + e});
            }
        }

        if (lwc.getProtectionCache() != null) {
            rows.add(new String[]{"protection cache", String.valueOf(lwc.getProtectionCache().size())});
        }

        // --- login plugin
        boolean loginActive = com.griefcraft.util.AuthGate.isActive();
        String loginPlugin = com.griefcraft.util.AuthGate.getPluginName();
        rows.add(new String[]{"login plugin", loginActive ? (loginPlugin == null ? "unknown" : loginPlugin) + " (active)" : "none"});

        // --- integrations
        List<String> found = new ArrayList<String>();
        List<String> missing = new ArrayList<String>();

        for (String name : INTEGRATIONS) {
            Plugin plugin = Bukkit.getPluginManager().getPlugin(name);

            if (plugin != null && plugin.isEnabled()) {
                found.add(name);
            } else {
                missing.add(name);
            }
        }

        rows.add(new String[]{"integrations on", found.isEmpty() ? "none" : join(found)});
        rows.add(new String[]{"integrations off", join(missing)});

        // --- output
        sender.sendMessage(Colors.Yellow + "LWC debug");

        for (String[] row : rows) {
            sender.sendMessage(Colors.Gray + pad(row[0], 20) + Colors.White + row[1]);
        }

        lwc.log("Debug requested by " + sender.getName());

        for (String[] row : rows) {
            lwc.log("  " + pad(row[0], 20) + row[1]);
        }
    }

    private static String join(List<String> values) {
        StringBuilder builder = new StringBuilder();

        for (String value : values) {
            if (builder.length() > 0) {
                builder.append(", ");
            }

            builder.append(value);
        }

        return builder.toString();
    }

    /**
     * What the update check answered.
     * <p/>
     * Reads the cached result of the startup check, it does <b>not</b> ask GitHub
     * again: this command runs on the main thread and a five second network call
     * would stall the tick. On an up-to-date server the console is silent by
     * design, which is indistinguishable from "the check never worked" - this is
     * where the answer can actually be read.
     *
     * @param lwc the plugin
     * @return a one-line summary, never null
     */
    private static String describeUpdateCheck(LWC lwc) {
        if (!lwc.getConfiguration().getBoolean("core.updateNotifier", true)) {
            return "disabled (core.updateNotifier: false)";
        }

        Updater updater = lwc.getPlugin().getUpdater();

        if (updater == null || !updater.hasChecked()) {
            return "not finished yet (the check runs once, on a delayed async task)";
        }

        Version current = LWCInfo.FULL_VERSION;
        Version latest = updater.getLastKnownLatest();

        if (latest == null) {
            return "unreachable (no answer from the releases API)";
        }

        String running = current == null ? "unknown" : current.toString();

        if (current != null && latest.newerThan(current)) {
            return "update available: v" + latest + " (running v" + running + ")";
        }

        return "up to date (latest release v" + latest + ", running v" + running + ")";
    }

    private static String pad(String value, int length) {
        StringBuilder builder = new StringBuilder(String.valueOf(value));

        while (builder.length() < length) {
            builder.append(' ');
        }

        return builder.toString();
    }

}
