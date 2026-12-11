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

package com.griefcraft.migration;

import com.griefcraft.lwc.LWC;
import com.griefcraft.modules.pluginsupport.WorldGuard;
import com.griefcraft.util.StringUtil;
import org.bukkit.Material;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.logging.Logger;
import java.util.Locale;

public class ConfigPost300 implements MigrationUtility {
    private static Logger logger = Logger.getLogger("Patcher");

    // contains the core config equivalent key pairs
    // e.g locale->core.locale
    private static Map<String, String> mappings = null;

    public void run() {
        LWC lwc = LWC.getInstance();

        // use the plugin's own data folder: a server may rename plugins/ or load
        // the plugin from a sub folder, and the hard-coded path then missed the
        // files entirely, so the conversion never ran
        File coreDir = lwc.getPlugin().getDataFolder();
        File configFile = new File(coreDir, "lwc.properties");

        if (!configFile.exists()) {
            return;
        }

        // delete internal.ini
        new File(coreDir, "internal.ini").delete();
        logger.info("Converting lwc.properties to new variants");

        // we need to convert..
        populate();

        // load lwc.properties
        Properties old = new Properties();
        InputStream inputStream = null;

        try {
            inputStream = new FileInputStream(configFile);
            old.load(inputStream);
        } catch (Exception e) {
            e.printStackTrace();
            return;
        } finally {
            // a throw from load() (a malformed escape sequence) used to keep
            // the file handle, and on Windows that also blocks the delete()
            // at the end of this method
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (Exception e) { }
            }
        }

        // convert the easy to do mappings
        for (Map.Entry<String, String> entry : mappings.entrySet()) {
            String oldKey = entry.getKey();
            String newKey = entry.getValue();

            // The old "database" key can already say mysql: an operator who
            // moved to MySQL on an old build has exactly that, and the raw copy
            // below then wrote the value unchanged. PhysDB resolves the type
            // with Type.matchType(), which only knows "mysql"/"sqlite", so a
            // value such as "MySQL" (or the old "mysql-5") left the adapter
            // unusable and the SQLite conversion - the whole point of this
            // class - never ran.
            if (newKey.equals("database.adapter")) {
                String adapter = mysqlAdapter(old.getProperty(oldKey, ""));

                if (adapter != null) {
                    lwc.getConfiguration().setProperty(newKey, adapter);
                    continue;
                }
            }

            // Don't mind me, just making the converted values appear correctly!
            try {
                lwc.getConfiguration().setProperty(newKey, Integer.parseInt(old.getProperty(oldKey, "")));
            } catch (Exception e) {
                String value = old.getProperty(oldKey, "");

                if (value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")) {
                    lwc.getConfiguration().setProperty(newKey, Boolean.parseBoolean(old.getProperty(oldKey, "")));
                } else {
                    lwc.getConfiguration().setProperty(newKey, old.getProperty(oldKey, ""));
                }
            }

        }

        // custom mappings, can't be easily done

        // protection blacklist
        String protectionBlacklist = old.getProperty("protection-blacklist", "").trim();

        if (!protectionBlacklist.isEmpty()) {
            // lwc.properties is a hand-written file: its values are not
            // patterns, so neither the space replacement nor the split may be a
            // regex (String.replaceAll is one). A name with a stray "(" or "*"
            // threw out of the migration, and LWC started without any setting.
            String[] split = StringUtil.splitLiteral(protectionBlacklist.replace(' ', '_'), ",");

            for (String protection : split) {
                int blockId = 0;

                try {
                    blockId = Integer.parseInt(protection);
                } catch (NumberFormatException e) {
                }

                // if it's an int, convert it
                if (blockId > 0) {
                    // Material.getMaterial(id) is null above the vanilla range,
                    // and the id in lwc.properties is exactly where a server owner
                    // puts a modded block. Dereferencing it used to throw out of
                    // the migration, so the old config file was never converted
                    // and LWC started without any of its settings.
                    Material material = Material.getMaterial(blockId);

                    if (material == null) {
                        // nothing to translate: keep the id, which is what the
                        // new config accepts for a modded block anyway
                        protection = protection.trim();
                    } else {
                        protection = material.toString().toLowerCase(Locale.ROOT).replaceAll("block", "");

                        if (protection.endsWith("_")) {
                            protection = protection.substring(0, protection.length() - 1);
                        }
                    }
                }

                lwc.getConfiguration().setProperty("protections.blocks." + protection + ".enabled", false);
            }
        }

        // WorldGuard
        String enforceWorldGuard = old.getProperty("enforce-worldguard-regions");

        if (Boolean.parseBoolean(enforceWorldGuard)) {
            // The module is only registered on a server that actually runs
            // WorldGuard (LWC does it conditionally). getModule() then returns
            // null and the old code dereferenced it on the next line: every
            // other server that had enforce-worldguard-regions set - i.e. after
            // converting an old config - threw a NullPointerException on the
            // next start, very early in the plugin's setup.
            WorldGuard worldGuard = (WorldGuard) lwc.getModuleLoader().getModule(WorldGuard.class);

            if (worldGuard == null) {
                logger.info("enforce-worldguard-regions is set but WorldGuard is not running: skipping the WorldGuard conversion");
            } else {
                String oldRegions = old.getProperty("worldguard-allowed-regions", "");

                List<String> regions = splitRegions(oldRegions);

                worldGuard.set("worldguard.enabled", true);
                worldGuard.set("worldguard.regions", regions);
                worldGuard.save();
            }
        }

        // we're done, free up the mappings & save
        mappings = null;
        lwc.getConfiguration().save();
        configFile.delete();
    }

    /**
     * Split the old comma separated region list.
     * <p/>
     * the old file is written by hand, so it has spaces after the commas.
     * isRegionAllowed() compares an entry with a region name exactly, so
     * " spawn" never matched and the converted list silently allowed nothing.
     * Empty entries are dropped as well: "a,,b" used to produce a region whose
     * name is an empty string.
     *
     * @param oldRegions the value from lwc.properties
     * @return the trimmed, non-empty entries
     */
    static List<String> splitRegions(String oldRegions) {
        List<String> regions = new ArrayList<String>();

        if (oldRegions == null) {
            return regions;
        }

        // the list is typed by hand in the old file: match the separator literally
        for (String region : StringUtil.splitLiteral(oldRegions, ",")) {
            String trimmed = region.trim();

            if (trimmed.length() > 0) {
                regions.add(trimmed);
            }
        }

        return regions;
    }

    /**
     * Translate the old {@code database} property to the value the new config
     * understands, but only when it actually names an adapter.
     *
     * @param oldValue the value from lwc.properties
     * @return "mysql" or "sqlite", or null if the value is not an adapter name
     */
    static String mysqlAdapter(String oldValue) {
        if (oldValue == null) {
            return null;
        }

        String value = oldValue.trim().toLowerCase(Locale.ROOT);

        if (value.startsWith("mysql") || value.startsWith("mariadb")) {
            return "mysql";
        }

        if (value.startsWith("sqlite")) {
            return "sqlite";
        }

        return null;
    }

    // populate the mappings table with well the mappings
    private static void populate() {
        mappings = new HashMap<String, String>();

        mappings.put("allow-block-destruction", "protections.allowBlockDestruction");
        mappings.put("auto-update", "core.autoUpdate");
        mappings.put("database", "database.adapter");
        mappings.put("db-path", "database.path");
        mappings.put("default-menu-style", "core.defaultMenuStyle");
        mappings.put("deny-redstone", "protections.denyRedstone");
        mappings.put("flush-db-interval", "core.flushInterval");
        mappings.put("locale", "core.locale");
        mappings.put("mysql-database", "database.database");
        mappings.put("mysql-host", "database.host");
        mappings.put("mysql-pass", "database.password");
        mappings.put("mysql-user", "database.username");
        mappings.put("show-protection-notices", "core.showNotices");
        mappings.put("verbose", "core.verbose");
        mappings.put("op-is-lwcadmin", "core.opIsLWCAdmin");
    }

}
