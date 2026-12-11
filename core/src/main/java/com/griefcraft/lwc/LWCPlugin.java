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
import com.griefcraft.util.config.ConfigLocale;
import com.griefcraft.util.locale.LWCResourceBundle;
import com.griefcraft.util.locale.LocaleClassLoader;
import com.griefcraft.util.locale.ServerLanguage;
import com.griefcraft.util.locale.UTF8Control;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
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
     * The registered block listener, kept so a reload can re-read its config
     */
    private LWCBlockListener blockListener;

    /**
     * TRUE once the block listener was registered - the one listener that guards
     * a locked block, and the reason {@link #onEnable()} refuses to run on a
     * partial set of listeners.
     */
    private boolean blockListenerRegistered;

    /**
     * The message parser to parse messages with
     */
    private MessageParser messageParser;

    /**
     * LWC updater
     */
    private Updater updater;

    /**
     * The first listener {@link #registerEvents()} could not register.
     * <p/>
     * Kept so {@link #onEnable()} can report it (and refuse to pretend that a
     * plugin without listeners is working) after the remaining listeners were
     * registered anyway.
     */
    private Throwable registrationFailure;

    /**
     * The config files LWC ships a template for (see applyServerLanguage()).
     */
    private static final String[] CONFIG_FILES = {"core.yml", "limits.yml", "limitsv2.yml", "doors.yml",
            "magnet.yml", "worldguard.yml", "iconomy.yml"};

    @Override
    public boolean onCommand(CommandSender sender, Command command, String commandLabel, String[] args) {
        String commandName = command.getName().toLowerCase(Locale.ROOT);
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
        LWCCommandEvent evt = new LWCCommandEvent(sender, args[0].toLowerCase(Locale.ROOT), args.length > 1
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

        // A listener that cannot be registered - an older/newer Bukkit whose
        // Material or EntityType has no such field, i.e. a NoSuchFieldError -
        // used to be swallowed here without a single line in the log. LWC then
        // answered "loaded" and the database was fine, but no block or player
        // listener was attached: every locked chest opened for anybody, and
        // nothing at all said so. registerEvents() now registers each listener
        // separately and keeps the first failure, which is reported below.
        try {
            registerEvents();
        } catch (LinkageError e) {
            // a listener that cannot even be constructed (its class needs a
            // field or class this server does not have)
            if (registrationFailure == null) {
                registrationFailure = e;
            }
        } catch (RuntimeException e) {
            if (registrationFailure == null) {
                registrationFailure = e;
            }
        }

        if (registrationFailure != null) {
            if (!blockListenerRegistered) {
                // The block listener is what actually guards a chest: without it
                // every protection in the database still exists and is still
                // listed, but any player can open any locked block. Saying
                // "loaded" here would be a lie, so LWC is disabled - the same
                // answer a failed lwc.load() gets.
                // failedToEnable() is deliberately not used here: its hint says
                // the plugin is disabled, which is what happens right below
                logListenerFailure(registrationFailure);
                getLogger().severe(ServerLanguage.message("startup.listeners.failed"));
                Bukkit.getPluginManager().disablePlugin(this);
                return;
            }

            // The remaining listeners still guard the chests; the line above
            // names what was lost (entity protections, the login hooks, ...).
            // LWC stays enabled, so this must not look like a failed start.
            logListenerFailure(registrationFailure);
            getLogger().severe(ServerLanguage.message("startup.listeners.partial"));
        }
    }

    /**
     * Print the cause behind a listener that could not be registered.
     * <p/>
     * The class name and the message, not just the exception: a
     * {@code NoSuchFieldError} carries the field it wanted and nothing else, and
     * the admin has to know whether this is a server that is too old or too new.
     *
     * @param cause the failure
     */
    private void logListenerFailure(Throwable cause) {
        String message = cause.getMessage();

        if (message == null || message.length() == 0) {
            message = cause.getClass().getName();
        }

        getLogger().severe(cause.getClass().getName() + ": " + message);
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

        getLogger().severe(ServerLanguage.message("startup.failed", message));
        getLogger().severe(ServerLanguage.message("startup.failed.hint"));

        if (cause instanceof NoSuchMethodError || cause instanceof NoClassDefFoundError) {
            getLogger().severe(ServerLanguage.message("startup.failed.classconflict"));
            getLogger().severe(ServerLanguage.message("startup.failed.classconflict.hint"));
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
            log(ServerLanguage.message("startup.database.invalid-adapter", database.trim()));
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
            log(ServerLanguage.message("startup.locale.fallback", e.getMessage()));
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
            defaultBundle = readLocaleBundle(file, "lang/lwc_en.properties");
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
                optionalBundle = readLocaleBundle(file, "lang/lwc_" + localization + ".properties");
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
            log(ServerLanguage.message("startup.locale.default-missing"));
            throw e;
        } catch (IOException e) {
            // The jar itself could not be read: the file is locked by another
            // process on Windows, truncated, or was replaced while the server was
            // running. Answering null here left every message of the plugin
            // unusable - sendLocale() then said "the locale files could not be
            // loaded" for every single message, and the in-game type names and
            // /lwc info fell back to raw values - while the server kept working.
            //
            // The default English bundle is shipped inside this very jar, and the
            // class loader can read it without opening the file again, so it is
            // used instead: a server whose jar cannot be re-opened still answers
            // in English rather than in nothing at all. Only when even that is
            // unavailable (a jar built without lang/) is the parser left null.
            log(ServerLanguage.message("startup.locale.jar-unreadable", e.getMessage()));

            locale = loadDefaultFromClassLoader();

            if (locale == null) {
                // no bundle at all, not even through the class loader: this is a
                // jar without lang/, which cannot be repaired at runtime. The
                // parser stays null (hasMessageParser() answers false and every
                // caller of getMessageParser() checks it) instead of throwing a
                // MissingResourceException out of onEnable(), which the server
                // would report as a bare "Error occurred while enabling LWC".
                log(ServerLanguage.message("startup.locale.default-missing"));
                return;
            }

            log(ServerLanguage.message("startup.locale.fallback-default", "lang/lwc_en.properties"));

            messageParser = new SimpleMessageParser(locale);
            return;
        } finally {
            if (file != null) {
                try {
                    file.close();
                } catch (IOException e) {
                    log(ServerLanguage.message("startup.locale.jar-not-closed", e.getMessage()));
                }
            }
        }

        // create the message parser
        messageParser = new SimpleMessageParser(locale);
    }

    /**
     * Read the built-in English bundle through the class loader.
     * <p/>
     * Used when the plugin jar cannot be opened as a file (see
     * {@link #loadLocales()}): the class loader already has the jar open, so the
     * same entry can be read without touching the file again.
     *
     * @return the bundle, or null when the jar does not carry it
     */
    private LWCResourceBundle loadDefaultFromClassLoader() {
        InputStream stream = LWCPlugin.class.getResourceAsStream("/lang/lwc_en.properties");

        if (stream == null) {
            return null;
        }

        try {
            return new LWCResourceBundle(new PropertyResourceBundle(new InputStreamReader(stream, "UTF-8")));
        } catch (IOException e) {
            log(ServerLanguage.message("startup.locale.default-missing"));
            return null;
        } finally {
            try {
                stream.close();
            } catch (IOException e) {
            }
        }
    }

    /**
     * Read one locale bundle out of the plugin jar.
     * <p/>
     * The stream is closed here, in a finally: it used to be handed to
     * {@link InputStreamReader} and never closed. The reader is not reachable
     * afterwards (the bundle copies the values in its constructor), so every
     * <code>/lwc admin reload</code> leaked one open entry of the jar - and on
     * Windows an open handle can stop the jar from being replaced.
     *
     * @param file the plugin jar
     * @param path the entry path
     * @return the bundle
     * @throws IOException                 when the entry cannot be read
     * @throws MissingResourceException    when the jar does not contain it
     */
    private static PropertyResourceBundle readLocaleBundle(JarFile file, String path) throws IOException {
        InputStream stream = openLocaleEntry(file, path);

        try {
            return new PropertyResourceBundle(new InputStreamReader(stream, "UTF-8"));
        } finally {
            try {
                stream.close();
            } catch (IOException e) {
                // the bundle has already been read; a failing close of a jar
                // entry is not worth failing startup for
            }
        }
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

        // and the language the config files are created in. This has to happen
        // here: LWC's constructor loads core.yml, which extracts the shipped
        // file the first time, and that is the only moment where the default can
        // still be chosen (see applyServerLanguage()).
        getDataFolder().mkdirs();
        applyServerLanguage();
    }

    /**
     * Create the config files in the server's language.
     * <p/>
     * A HaswellCore-based server passes <code>-Dhaswellcore.language=ru</code>,
     * and the shipped <code>core.yml</code> is a template with an English
     * explanation above every key - i.e. a Russian server got an English config
     * (and <code>locale: en</code> in it, so even the in-game messages stayed
     * English although the server said "ru").
     * <p/>
     * Only files that do not exist yet are written (an existing config belongs to
     * the admin, so <code>locale: en</code> there stays as it was set), and only
     * when the requested language actually has a translated template. The one
     * exception is <code>core.yml</code>: without a translation its English
     * template is extracted and its <code>locale:</code> still follows the
     * server, so that a fresh install answers players in the language the server
     * was started with even when the explanations stay English.
     */
    private void applyServerLanguage() {
        String language = ServerLanguage.get();

        if (ServerLanguage.DEFAULT.equals(language)) {
            // the English template is what extractFile() would copy anyway
            return;
        }

        for (String file : CONFIG_FILES) {
            File target = new File(getDataFolder(), file);

            if (target.exists()) {
                // an existing config belongs to the admin: neither its comments
                // nor its locale are touched
                continue;
            }

            // Plain JavaPlugin#getResource() is passed a path without a leading
            // slash (the jar entry names carry none either): with the slash the
            // lookup silently answers null, and every file then fell back to the
            // English template. That is exactly the "deleted the LWC folder, it
            // came back in English" case.
            String resource = "config/" + language + "/" + file;

            boolean copied = resourceExists(resource) && copyResource(resource, target);

            if (file.equals("core.yml") && !copied) {
                // core.yml is always written here: without a translated template
                // the English one is extracted and only its language (not its
                // explanations) follows the server, so a fresh install still
                // answers its players in the language the server was started with
                extractConfig(target);
                copied = target.exists();
            }

            if (copied) {
                if (file.equals("core.yml")) {
                    // The in-game messages too: the shipped core.yml says locale: en,
                    // so a Russian server answered its players in English even though
                    // the server said "ru" in the launch flags.
                    //
                    // The line is rewritten in the file, not through
                    // Configuration.save(): that one dumps the parsed YAML back and
                    // every explanation above every key - i.e. the whole reason the
                    // language-specific template exists - is lost.
                    overrideLocale(target, language);
                }

                continue;
            }

            // A file without a translated template is left to extractFile(): it
            // writes the English one, with its English explanations. Parts of a
            // file in two languages would be worse.
        }
    }

    /**
     * Copy a resource out of the jar.
     *
     * @param resource the path inside the jar
     * @param target   the file to write
     * @return TRUE when the file was written
     */
    private boolean copyResource(String resource, File target) {
        byte[] content = readJarEntry(resource);

        if (content == null) {
            getLogger().warning(ServerLanguage.message("startup.config.write-failed", target.getName(),
                    resource + " is missing from the jar"));

            return false;
        }

        OutputStream output = null;

        try {
            output = new FileOutputStream(target);
            output.write(content);

            return true;
        } catch (IOException e) {
            getLogger().warning(ServerLanguage.message("startup.config.write-failed", target.getName(), e.getMessage()));
            return false;
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException e) {
                }
            }
        }
    }

    /**
     * Write the shipped English core.yml into the data folder.
     *
     * @param target the file to create
     */
    private void extractConfig(File target) {
        if (!copyResource("config/core.yml", target)) {
            getLogger().warning(ServerLanguage.message("startup.config.write-failed", target.getName(),
                    "config/core.yml is missing from the jar"));
        }
    }

    /**
     * Does the plugin jar contain this entry?
     *
     * @param path the entry path, without a leading slash
     * @return TRUE when it is there
     */
    private boolean resourceExists(String path) {
        JarFile file = null;

        try {
            file = new JarFile(getFile());

            return file.getJarEntry(path) != null;
        } catch (IOException e) {
            return false;
        } finally {
            if (file != null) {
                try {
                    file.close();
                } catch (IOException e) {
                }
            }
        }
    }

    /**
     * Read an entry of the plugin jar into memory.
     * <p/>
     * This is read straight out of the jar instead of through
     * {@link org.bukkit.plugin.Plugin#getResource(String)}: the entries are then
     * looked up by their exact name, and a missing one is a plain null instead of
     * depending on how the server resolves the path.
     *
     * @param path the entry path, without a leading slash
     * @return the entry's bytes, or null when the jar does not contain it
     */
    private byte[] readJarEntry(String path) {
        JarFile file = null;

        try {
            file = new JarFile(getFile());
            java.util.zip.ZipEntry entry = file.getJarEntry(path);

            if (entry == null) {
                return null;
            }

            InputStream stream = file.getInputStream(entry);

            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int length;

                while ((length = stream.read(buffer)) > 0) {
                    out.write(buffer, 0, length);
                }

                return out.toByteArray();
            } finally {
                stream.close();
            }
        } catch (IOException e) {
            return null;
        } finally {
            if (file != null) {
                try {
                    file.close();
                } catch (IOException e) {
                }
            }
        }
    }

    /**
     * Set <code>core.locale</code> in a freshly copied core.yml, keeping the file
     * exactly as it is otherwise (comments, order, indentation, line endings).
     * <p/>
     * Only the <code>locale:</code> line inside the <code>core:</code> section is
     * replaced, and this is only ever called on a file that was written a moment
     * ago from the template - a value an admin set by hand is never touched.
     *
     * @param file     the config file
     * @param language the language to write
     */
    private void overrideLocale(File file, String language) {
        try {
            writeFile(file, ConfigLocale.withLocale(readFile(file), language));
        } catch (IOException e) {
            getLogger().warning(ServerLanguage.message("startup.config.locale-not-set", e.getMessage()));
        }
    }

    /**
     * Read a text file as UTF-8.
     *
     * @param file the file
     * @return its content
     * @throws IOException when it cannot be read
     */
    private String readFile(File file) throws IOException {
        InputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return out.toString("UTF-8");
        } finally {
            try {
                stream.close();
            } catch (IOException e) {
            }
        }
    }

    /**
     * Write a text file as UTF-8.
     *
     * @param file    the file
     * @param content what to write
     * @throws IOException when it cannot be written
     */
    private void writeFile(File file, String content) throws IOException {
        OutputStream stream = new FileOutputStream(file);

        try {
            stream.write(content.getBytes("UTF-8"));
        } finally {
            try {
                stream.close();
            } catch (IOException e) {
            }
        }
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

        // Each listener on its own: the four registrations sat in one block, so
        // the first one the server refused took the other three with it - the
        // player listener failing meant that the block listener, which is what
        // actually guards a chest, was never registered either. The first
        // failure is reported once by onEnable() and every listener that does
        // register keeps working.
        registerListener(pluginManager, new LWCPlayerListener(this), "player");
        registerListener(pluginManager, new LWCEntityListener(this), "entity");

        // kept: LWC.reload() has to re-read optional.blacklistedBlocks into it
        blockListener = new LWCBlockListener(this);
        blockListenerRegistered = registerListener(pluginManager, blockListener, "block");

        registerListener(pluginManager, new LWCServerListener(this), "server");
    }

    /**
     * Register one listener, remembering the first failure.
     * <p/>
     * The failure is not rethrown here: {@link #onEnable()} reports it (and
     * keeps the plugin from pretending that it works), while the remaining
     * listeners are still registered. A listener that throws while being
     * constructed is reported the same way.
     *
     * @param pluginManager the server's plugin manager
     * @param listener      the listener to register
     * @param name          the short name used in the log
     * @return TRUE when the listener was registered
     */
    private boolean registerListener(PluginManager pluginManager, Listener listener, String name) {
        try {
            pluginManager.registerEvents(listener, this);
            return true;
        } catch (LinkageError e) {
            // the class the listener needs is not the one this build was
            // compiled against: keep the others, report the first one
            if (registrationFailure == null) {
                registrationFailure = e;
            }

            getLogger().severe(ServerLanguage.message("startup.listeners.one-failed", name, e));
            return false;
        } catch (RuntimeException e) {
            // an incompatible server answering "plugin is disabled" or a
            // listener it cannot instrument
            if (registrationFailure == null) {
                registrationFailure = e;
            }

            getLogger().severe(ServerLanguage.message("startup.listeners.one-failed", name, e));
            return false;
        }
    }

    /**
     * @return the block listener, or null before onEnable() registered it
     */
    public LWCBlockListener getBlockListener() {
        return blockListener;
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
