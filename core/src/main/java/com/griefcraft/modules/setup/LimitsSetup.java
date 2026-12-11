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

package com.griefcraft.modules.setup;

import com.griefcraft.lwc.LWC;
import com.griefcraft.modules.limits.LimitsV2;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.util.Colors;
import com.griefcraft.util.config.Configuration;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;

public class LimitsSetup extends JavaModule {

    @Override
    public void onCommand(LWCCommandEvent event) {
        if (event.isCancelled()) {
            return;
        }

        if (!event.hasFlag("s", "setup")) {
            return;
        }

        LWC lwc = event.getLWC();
        CommandSender sender = event.getSender();
        String[] args = event.getArgs();

        if (args.length == 0 || !args[0].equals("limits")) {
            return;
        }

        // we have the right command
        event.setCancelled(true);

        // Load limits v2
        //
        // The module is only registered when limitsv2.yml exists (see loadAll()),
        // and getModule() answers null then. The cast and the dereferences below
        // used to throw a NullPointerException out of /lwc setup limits instead
        // of telling the admin why there is nothing to set up.
        LimitsV2 limits = (LimitsV2) lwc.getModuleLoader().getModule(LimitsV2.class);

        if (limits == null) {
            sender.sendMessage(Colors.Red + "LimitsV2 is not loaded: limitsv2.yml is missing from the LWC folder.");
            return;
        }

        // Send them the default limits
        if (args.length == 1) {
            sender.sendMessage("Default limits:");
            limits.sendLimits(sender, null, limits.getDefaultLimits());
        } else {
            String name = args[1];
            boolean isGroup = false;

            if (name.startsWith("g:")) {
                isGroup = true;
                name = name.substring(2);
            }

            // They just want to know the limits
            if (args.length == 2) {
                // if they're a player it is simple
                if (!isGroup) {
                    List<LimitsV2.Limit> found = limits.getPlayerLimits().get(name.toLowerCase(Locale.ROOT));
                    Player target = lwc.getPlugin().getServer().getPlayer(name);

                    if (found == null) {
                        sender.sendMessage(Colors.Red + "Player override not found.");
                    } else {
                        limits.sendLimits(sender, target, found);
                    }
                } else {
                    // groupLimits is keyed lowercase (LimitsV2.loadLimits), so
                    // "g:Admins" used to answer "Group override not found"
                    // even though the group was there
                    List<LimitsV2.Limit> found = limits.getGroupLimits().get(name.toLowerCase(Locale.ROOT));

                    if (found == null) {
                        sender.sendMessage(Colors.Red + "Group override not found.");
                    } else {
                        limits.sendLimits(sender, null, found);
                    }
                }

            } else {
                Configuration configuration = limits.getConfiguration();

                // Generate the base path
                String path;
                boolean modified = false;

                if (name.equalsIgnoreCase("default")) {
                    path = "defaults.";
                } else if (isGroup) {
                    // LimitsV2 keys its group map on the lowercase name, so
                    // "g:Admins" and "g:admins" have to land on the same entry.
                    // Writing the name as typed created "groups.Admins" next to
                    // an existing "groups.admins": the admin saw the new limits
                    // applied, but the old section stayed behind and the next
                    // edit of either one looked like it had no effect.
                    path = "groups." + getCaseCorrectGroupName(configuration, name) + ".";
                } else {
                    path = "players." + getCaseCorrectPlayerName(configuration, name) + ".";
                }

                // If they only gave an integer, we assume it's to be the default
                if (args.length == 3) {
                    Object value;

                    if (args[2].equalsIgnoreCase("unlimited")) {
                        value = "unlimited";
                    } else {
                        try {
                            value = Integer.parseInt(args[2]);
                        } catch (NumberFormatException e) {
                            sender.sendMessage(Colors.Red + "Invalid number for \"" + args[2] + "\"");
                            return;
                        }
                    }

                    configuration.setProperty(path + "default", value);
                    modified = true;
                } else {
                    // Begin scanning
                    for (int index = 2; index < args.length; index += 2) {
                        // A trailing key with no value: "/lwc setup limits Notch
                        // stone 5 dirt" used to reach args[index + 1] and throw
                        // ArrayIndexOutOfBoundsException out of the command
                        // (the guard above compared with ">" instead of ">=").
                        if (index + 1 >= args.length) {
                            sender.sendMessage(Colors.Red + "Missing value for \"" + args[index] + "\"");
                            return;
                        }

                        String key = args[index];
                        String value = args[index + 1];

                        Object intValue;

                        if (value.equalsIgnoreCase("unlimited")) {
                            intValue = value;
                        } else {
                            try {
                                // attempt to parse it as an integer (it must always be one)
                                intValue = Integer.parseInt(value);
                            } catch (NumberFormatException e) {
                                sender.sendMessage(Colors.Red + "Invalid number for: \"" + value + "\"!");
                                return;
                            }
                        }

                        // Is it a default?
                        if (key.equalsIgnoreCase("default")) {
                            configuration.setProperty(path + "default", intValue);
                            modified = true;
                        } else {
                            // it should be a material
                            Material material = Material.getMaterial(key.toUpperCase(Locale.ROOT));

                            // if it's null, try to parse it as a block value
                            if (material == null) {
                                try {
                                    material = Material.getMaterial(Integer.parseInt(key));
                                } catch (NumberFormatException e) { }
                            }

                            if (material == null) {
                                // the material is the key; reporting the value
                                // told the admin about a number that was fine
                                sender.sendMessage(Colors.Red + "Invalid material/block: \"" + key + "\"!");
                                return;
                            }

                            // good good
                            configuration.setProperty(path + material.toString().toLowerCase(Locale.ROOT), intValue);
                            modified = true;
                        }
                    }
                }

                // If we modified the config we need to save it and reload
                if (modified) {
                    configuration.save();
                    limits.reload();
                    sender.sendMessage(Colors.Green + "Set the limits for \"" + name + "\" successfully.");
                }
            }

        }
    }

    /**
     * Gets the case correct player name in the limits config
     *
     * @param player
     * @return
     */
    private String getCaseCorrectGroupName(Configuration configuration, String group) {
        List<String> keys = configuration.getKeys("groups");

        if (keys != null) {
            for (String key : keys) {
                if (key.equalsIgnoreCase(group)) {
                    return key;
                }
            }
        }

        // Not found, so we are creating a new section. It is written in the
        // lowercase form LimitsV2 looks up, so a later edit reaches this entry
        // whichever case it is typed in.
        return group.toLowerCase(Locale.ROOT);
    }

    /**
     * Gets the case correct player name in the limits config
     *
     * @param configuration
     * @param player
     * @return
     */
    private String getCaseCorrectPlayerName(Configuration configuration, String player) {
        return resolvePlayerSectionName(configuration.getKeys("players"), player);
    }

    /**
     * The section name a player's limits are written under.
     * <p/>
     * An existing entry keeps its spelling, so "/lwc setup limits Notch stone
     * 5" edits the same "players.Notch" that is already in limitsv2.yml. A new
     * one is created in the lowercase form LimitsV2 looks up (loadLimits()
     * keys playerLimits on the lower-cased name): writing the name as typed
     * created "players.Notch" next to the "players.notch" the plugin reads, so
     * the admin was told the limits were set and the player kept the defaults
     * until the entry was renamed by hand.
     *
     * @param existing the keys of the players section, may be null
     * @param player   the player name as typed
     * @return the section name to write
     */
    static String resolvePlayerSectionName(List<String> existing, String player) {
        if (player == null) {
            return null;
        }

        if (existing != null) {
            for (String key : existing) {
                if (key != null && key.equalsIgnoreCase(player)) {
                    return key;
                }
            }
        }

        return player.toLowerCase(Locale.ROOT);
    }

}
