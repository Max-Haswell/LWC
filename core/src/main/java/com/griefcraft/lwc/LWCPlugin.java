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

package com.griefcraft.lwc;

import com.griefcraft.listeners.LWCBlockListener;
import com.griefcraft.listeners.LWCEntityListener;
import com.griefcraft.listeners.LWCPlayerListener;
import com.griefcraft.listeners.LWCServerListener;
import com.griefcraft.scripting.ModuleLoader;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.sql.Database;
import com.griefcraft.util.StringUtil;
import com.griefcraft.util.Updater;
import com.griefcraft.util.locale.LWCResourceBundle;
import com.griefcraft.util.locale.LocaleClassLoader;
import com.griefcraft.util.locale.UTF8Control;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;
import java.util.jar.JarFile;

public class LWCPlugin extends JavaPlugin {

    /**
     * The LWC instance
     */
    private LWC lwc;

    /**
     * The message parser to parse messages with
     */
    private MessageParser messageParser;

    /**
     * LWC updater
     */
    private Updater updater;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String commandLabel, String[] args) {
        String commandName = command.getName().toLowerCase();
        String argString = StringUtil.join(args, 0);
        boolean isPlayer = (sender instanceof Player); // check if they're a player

        // these can only apply to players, not the console (who has absolute player :P)
        if (isPlayer) {
            // Aliases
            String aliasCommand = null;
            String[] aliasArgs = new String[0];

            if (commandName.equals("cpublic")) {
                aliasCommand = "create";
                aliasArgs = new String[]{"public"};
            } else if (commandName.equals("cpassword")) {
                aliasCommand = "create";
                aliasArgs = StringUtil.splitLiteral("password " + argString, " ");
            } else if (commandName.equals("cprivate") || commandName.equals("lock")) {
                aliasCommand = "create";
                aliasArgs = StringUtil.splitLiteral("private " + argString, " ");
            } else if (commandName.equals("cdonation")) {
                aliasCommand = "create";
                aliasArgs = StringUtil.splitLiteral("donation " + argString, " ");
            } else if (commandName.equals("cmodify")) {
                aliasCommand = "modify";
                aliasArgs = argString.isEmpty() ? new String[0] : StringUtil.splitLiteral(argString, " ");
            } else if (commandName.equals("cinfo")) {
                aliasCommand = "info";
            } else if (commandName.equals("cunlock")) {
                aliasCommand = "unlock";
                aliasArgs = argString.isEmpty() ? new String[0] : StringUtil.splitLiteral(argString, " ");
            } else if (commandName.equals("cremove") || commandName.equals("unlock")) {
                aliasCommand = "remove";
                aliasArgs = new String[]{"protection"};
            } else if (commandName.equals("climits")) {
                aliasCommand = "limits";
                aliasArgs = argString.isEmpty() ? new String[0] : StringUtil.splitLiteral(argString, " ");
            } else if (commandName.equals("cadmin")) {
                aliasCommand = "admin";
                aliasArgs = argString.isEmpty() ? new String[0] : StringUtil.splitLiteral(argString, " ");
            } else if (commandName.equals("cremoveall")) {
                aliasCommand = "remove";
                aliasArgs = new String[]{"allprotections"};
            }

            // Flag aliases
            if (commandName.equals("credstone")) {
                aliasCommand = "flag";
                aliasArgs = StringUtil.splitLiteral("redstone " + argString, " ");
            } else if (commandName.equals("cmagnet")) {
                aliasCommand = "flag";
                aliasArgs = StringUtil.splitLiteral("magnet " + argString, " ");
            } else if (commandName.equals("cexempt")) {
                aliasCommand = "flag";
                aliasArgs = StringUtil.splitLiteral("exemption " + argString, " ");
            } else if (commandName.equals("cautoclose")) {
                aliasCommand = "flag";
                aliasArgs = StringUtil.splitLiteral("autoclose " + argString, " ");
            } else if (commandName.equals("callowexplosions") || commandName.equals("ctnt")) {
                aliasCommand = "flag";
                aliasArgs = StringUtil.splitLiteral("allowexplosions " + argString, " ");
            } else if (commandName.equals("chopper")) {
                aliasCommand = "flag";
                aliasArgs = StringUtil.splitLiteral("hopper " + argString, " ");
            }

            // Mode aliases
            if (commandName.equals("cdroptransfer")) {
                aliasCommand = "mode";
                aliasArgs = StringUtil.splitLiteral("droptransfer " + argString, " ");
            } else if (commandName.equals("cpersist")) {
                aliasCommand = "mode";
                aliasArgs = StringUtil.splitLiteral("persist " + argString, " ");
            } else if (commandName.equals("cnospam")) {
                aliasCommand = "mode";
                aliasArgs = StringUtil.splitLiteral("nospam " + argString, " ");
            }

            if (aliasCommand != null) {
                lwc.getModuleLoader().dispatchEvent(new LWCCommandEvent(sender, aliasCommand, aliasArgs));
                return true;
            }
        }

        if (args.length == 0) {
            lwc.sendFullHelp(sender);
            return true;
        }

        ///// Dispatch command to modules
        // the remaining arguments can be free text as well ("/lwc -c password a.*b"
        // is split here), so the separator has to be literal
        LWCCommandEvent evt = new LWCCommandEvent(sender, args[0].toLowerCase(), args.length > 1
                ? StringUtil.splitLiteral(StringUtil.join(args, 1), " ") : new String[0]);
        lwc.getModuleLoader().dispatchEvent(evt);

        if (evt.isCancelled()) {
            return true;
        }

        if (!isPlayer) {
            lwc.sendLocale(sender, "lwc.commandnotsupported");
            return true;
        }

        return false;
    }

    public void onDisable() {
        LWC.ENABLED = false;

        if (lwc != null) {
            lwc.destruct();
        }

        // cancel all tasks we created
        getServer().getScheduler().cancelTasks(this);
    }

    public void onEnable() {
        preload();
        lwc = new LWC(this);

        LWCInfo.setVersion(getDescription().getVersion());
        LWC.ENABLED = true;

        loadLocales();

        // loadDatabase() is NOT called here any more: LWC's constructor has
        // already built the protection cache and the backup manager, but the
        // database itself is created later, inside LWC.load() - and that is
        // where the engine is resolved now. Deciding here meant deciding twice,
        // and the second place had to remember to agree.

        // Load the rest of LWC. A failure here used to bubble up to the server as
        // a raw "Error occurred while enabling LWC" with no hint, so it is caught
        // here and explained instead.
        try {
            lwc.load();
        } catch (Throwable e) {
            failedToEnable(e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        try {
            registerEvents();
        } catch (NoSuchFieldError e) {
        }
    }

    /**
     * Report a failure that must not silently leave LWC half-enabled.
     * <p/>
     * Historically an exception thrown from {@link com.griefcraft.lwc.LWC#load()}
     * escaped into the server log as "Error occurred while enabling LWC (Is it up
     * to date?)" with commands and listeners never registered, so locks stopped
     * working while the plugin still looked loaded. Now the cause is logged with
     * the plugin prefix and LWC is disabled explicitly, which is honest and easy
     * to spot in the log.
     *
     * @param cause
     */
    public void failedToEnable(Throwable cause) {
        String message = cause.getMessage();

        if (message == null || message.length() == 0) {
            message = cause.getClass().getName();
        }

        getLogger().severe("LWC could not start: " + message);
        getLogger().severe("Fix the problem above and restart the server; LWC is disabled until then.");

        if (cause instanceof NoSuchMethodError || cause instanceof NoClassDefFoundError) {
            getLogger().severe("This is a class conflict with another plugin: two plugins ship the same");
            getLogger().severe("package and the server picked the wrong copy. Report it with this log line:");
            getLogger().severe("  " + cause);
        }
    }

    /**
     * Load the database
     */
    public void loadDatabase() {
        String database = lwc.getConfiguration().getString("database.adapter");

        // core.yml documents "sqlite, mysql or mariadb", and Database.Type
        // itself accepts mariadb (matchType() maps it to the MySQL adapter), but
        // this check only knew the literal "mysql". An operator who followed the
        // documentation therefore got SQLite: MariaDB was never contacted and
        // LWC silently ran on a fresh local file, i.e. every lock looked gone.
        Database.Type type = database == null ? null : Database.Type.matchType(database.trim());

        Database.DefaultType = type == null ? Database.Type.SQLite : type;

        if (database != null && !database.trim().isEmpty() && type == null) {
            log("Unknown database.adapter \"" + database.trim() + "\", using sqlite. Valid values are sqlite, mysql and mariadb.");
        }
    }

    /**
     * Load LWC localizations
     */
    public void loadLocales() {
        LWCResourceBundle locale;
        // read before the jar is opened: getCurrentLocale() goes through the
        // configuration, and the caller reads that same setting right after
        // this method returns. A locale that cannot be read (a config file
        // that was just deleted, a null configuration during a reload) used to
        // throw out of onEnable() before the built-in English bundle was even
        // opened, so LWC had no messages at all.
        String localization;

        try {
            localization = getCurrentLocale();
        } catch (RuntimeException e) {
            log("Could not read core.locale, using the built-in English messages: " + e.getMessage());
            localization = "en";
        }

        // located in plugins/LWC/locale/, values in that overrides the ones in the default :-)
        ResourceBundle optionalBundle = null;

        // /lwc admin reload calls this again, and the jar file used to stay open
        // every single time: on Windows a running server then refused to let the
        // jar be replaced, and each reload leaked a handle on Linux as well
        JarFile file = null;

        try {
            ResourceBundle defaultBundle;

            // Open the LWC jar file
            file = new JarFile(getFile());

            // Attempt to load the default locale
            //
            // getJarEntry() answers null for an entry the jar does not have, and
            // getInputStream(null) then throws NullPointerException - which is
            // not an IOException and not a MissingResourceException, so it
            // escaped onEnable() as a bare NPE. A repackaged or shaded jar, or a
            // build that lost the lang/ folder, therefore failed to start with
            // no explanation at all. Report it as a missing resource instead, so
            // the handler below says what is wrong.
            defaultBundle = new PropertyResourceBundle(new InputStreamReader(openLocaleEntry(file, "lang/lwc_en.properties"), "UTF-8"));
            locale = new LWCResourceBundle(defaultBundle);

            try {
                optionalBundle = ResourceBundle.getBundle("lwc", new Locale(localization), new LocaleClassLoader(), new UTF8Control());
            } catch (MissingResourceException e) {
            }

            if (optionalBundle != null) {
                locale.addExtensionBundle(optionalBundle);
            }

            // and now check if a bundled locale the same as the server's locale exists
            try {
                optionalBundle = new PropertyResourceBundle(new InputStreamReader(openLocaleEntry(file, "lang/lwc_" + localization + ".properties"), "UTF-8"));
            } catch (MissingResourceException e) {
            } catch (NullPointerException e) {
                // file wasn't found :p - that's ok
            }

            // ensure both bundles aren't the same
            if (defaultBundle == optionalBundle) {
                optionalBundle = null;
            }

            if (optionalBundle != null) {
                locale.addExtensionBundle(optionalBundle);
            }
        } catch (MissingResourceException e) {
            log("We are missing the default locale in LWC.jar.. What happened to it? :-(");
            throw e;
        } catch (IOException e) {
            log("Uh-oh: " + e.getMessage());
            return;
        } finally {
            if (file != null) {
                try {
                    file.close();
                } catch (IOException e) {
                    log("Could not close the LWC jar after loading locales: " + e.getMessage());
                }
            }
        }

        // create the message parser
        messageParser = new SimpleMessageParser(locale);
    }

    /**
     * Open a locale file from the plugin jar.
     * <p/>
     * A missing entry has to surface as {@link MissingResourceException}, which
     * the caller already handles, and not as a NullPointerException out of
     * {@code getInputStream(null)}.
     *
     * @param file the plugin jar
     * @param path the entry path
     * @return the stream of that entry
     * @throws MissingResourceException when the jar does not contain it
     */
    private static InputStream openLocaleEntry(JarFile file, String path) {
        java.util.zip.ZipEntry entry = file.getJarEntry(path);

        if (entry == null) {
            throw new MissingResourceException("Missing locale file in the LWC jar: " + path, LWCPlugin.class.getName(), path);
        }

        try {
            return file.getInputStream(entry);
        } catch (IOException e) {
            throw new MissingResourceException("Could not read " + path + " from the LWC jar: " + e.getMessage(),
                    LWCPlugin.class.getName(), path);
        }
    }

    /**
     * Load shared libraries and other misc things
     */
    private void preload() {
        // Database drivers are bundled in the jar, so nothing is downloaded at startup.
        updater = new Updater();

        // Resolve the data folder once, before any config, locale or backup file
        // is touched. A server that renames plugins/ (or loads the plugin from a
        // sub folder) otherwise got an empty config folder and LWC looked
        // unconfigured even though its files were right next to the jar.
        String dataFolder = getDataFolder().getAbsolutePath();

        if (!dataFolder.endsWith(File.separator)) {
            dataFolder += File.separator;
        }

        ModuleLoader.ROOT_PATH = dataFolder;
    }

    /**
     * Log a string to the console
     *
     * @param str
     */
    private void log(String str) {
        getLogger().info(str);
    }

    /**
     * Register all of the events used by LWC
     */
    private void registerEvents() {
        PluginManager pluginManager = Bukkit.getServer().getPluginManager();
        pluginManager.registerEvents(new LWCPlayerListener(this), this);
        pluginManager.registerEvents(new LWCEntityListener(this), this);
        pluginManager.registerEvents(new LWCBlockListener(this), this);
        pluginManager.registerEvents(new LWCServerListener(this), this);
    }

    /**
     * @return the current locale in use
     */
    public String getCurrentLocale() {
        String locale = lwc.getConfiguration().getString("core.locale", "en");

        // An empty value is easy to produce by accident (core.locale: with
        // nothing after it). new Locale("") is not the same as new Locale("en"):
        // it makes ResourceBundle look for the base bundle, so the server ran
        // with the built-in English strings while the admin had set their own
        // locale - and the same empty string was used for
        // lang/lwc_.properties, which does not exist.
        if (locale == null || locale.trim().isEmpty()) {
            return "en";
        }

        return locale.trim();
    }

    /**
     * @return the LWC instance
     */
    public LWC getLWC() {
        return lwc;
    }

    /**
     * Gets the message parser
     * @return
     */
    public MessageParser getMessageParser() {
        return messageParser;
    }

    /**
     * @return TRUE once the locale bundles are loaded and messages can be parsed
     */
    public boolean hasMessageParser() {
        return messageParser != null;
    }

    /**
     * @return the Updater instance
     */
    public Updater getUpdater() {
        return updater;
    }

    @Override
    public File getFile() {
        return super.getFile();
    }

}
