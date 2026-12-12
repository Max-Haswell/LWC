package com.griefcraft.util;

import com.griefcraft.lwc.LWC;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Tells whether a player has finished logging in, using whichever login plugin
 * is installed.
 * <p/>
 * The problem this solves: LWC's password protections are a hash in the LWC
 * database and have nothing to do with the player's account. A player who is
 * still sitting on the AuthMe/LoginSecurity prompt is not authenticated at all,
 * yet LWC happily hands them anything they can reach - so a password protection
 * can be opened by whoever walks up to an unauthenticated player (#714, #805,
 * #660).
 * <p/>
 * Every login plugin is called through reflection, for the same reason
 * CreeperHeal is (see the 4.5.14 fix, #672): a hard dependency on a class from
 * a plugin that is not installed makes the whole listener fail to load with
 * {@code NoClassDefFoundError}, and a hard dependency on a version that moved
 * a method turns into {@code NoSuchMethodError} from inside an event handler.
 * Here an absent plugin simply means "no login plugin", i.e. everything works
 * exactly as before.
 * <p/>
 * The check is resolved once and cached: it is called from the interaction hot
 * path. If the resolved call ever fails, the check disables itself instead of
 * denying access to the whole server.
 */
public final class AuthGate {

    /**
     * What a resolved login plugin can answer
     */
    private interface Check {

        /**
         * @param player the player
         * @return TRUE if the player has logged in
         * @throws Exception if the plugin's API did not behave
         */
        boolean isAuthenticated(Player player) throws Exception;

    }

    /**
     * Login plugins LWC knows how to ask, in order of preference
     */
    private static final String[] CANDIDATES = { "AuthMe", "LoginSecurity" };

    /**
     * Null = not resolved yet, FALSE = no usable login plugin
     * <p/>
     * Volatile together with the other two fields. {@link #resolve()} writes them
     * under the class lock, but every reader ({@link #isActive()},
     * {@link #isAuthenticated(Player)}, {@link #getPluginName()}) reads them
     * without one, and {@link #isAuthenticated(Player)} clears them from the
     * server thread when the plugin's API throws. Without volatile a reader could
     * pair the new {@code active} with a stale {@code check} or a stale
     * {@code pluginName} - which is exactly the pair {@code /lwc admin debug}
     * prints - and could keep answering from a hook that was switched off.
     */
    private static volatile Boolean active = null;

    private static volatile Check check = null;

    private static volatile String pluginName = null;

    private AuthGate() {
    }

    /**
     * Forget the cached resolution; used on reload and when a plugin is enabled
     * or disabled after LWC.
     */
    public static void reset() {
        active = null;
        check = null;
        pluginName = null;
    }

    /**
     * Is a supported login plugin installed and usable right now?
     *
     * @return TRUE if login state can be determined
     */
    public static boolean isActive() {
        resolve();
        return Boolean.TRUE.equals(active);
    }

    /**
     * Name of the login plugin LWC talks to, or null
     *
     * @return plugin name
     */
    public static String getPluginName() {
        resolve();
        return pluginName;
    }

    /**
     * Has this player finished logging in?
     * <p/>
     * Returns TRUE when no login plugin is present, or when its API cannot be
     * reached: LWC must never lock everybody out because an optional plugin
     * changed shape. That case is logged once.
     *
     * @param player the player to check
     * @return TRUE if the player may use protections
     */
    public static boolean isAuthenticated(Player player) {
        if (player == null) {
            return true;
        }

        resolve();

        if (!Boolean.TRUE.equals(active) || check == null) {
            return true;
        }

        try {
            return check.isAuthenticated(player);
        } catch (Throwable error) {
            // A broken hook must not deny access to everyone; disable it and
            // say so once instead of spamming the console per interaction.
            log("Login plugin " + pluginName + " could not be queried (" + error + "); login check disabled.");
            // pluginName is forgotten as well. It used to stay behind, and
            // /lwc admin debug then reported "<plugin> (active)" next to a check
            // that had just been switched off, because isActive() only reads
            // `active` while getPluginName() reads this field.
            active = Boolean.FALSE;
            check = null;
            pluginName = null;
            return true;
        }
    }

    /**
     * Resolve the hook once, if it has not been resolved yet.
     */
    private static synchronized void resolve() {
        if (active != null) {
            return;
        }

        active = Boolean.FALSE;
        check = null;
        pluginName = null;

        if (Bukkit.getServer() == null) {
            return;
        }

        for (String name : CANDIDATES) {
            Plugin plugin = Bukkit.getPluginManager().getPlugin(name);

            if (plugin == null || !plugin.isEnabled()) {
                continue;
            }

            Check resolved = resolveCheck(name);

            if (resolved == null) {
                log("Login plugin " + name + " found, but its API has no method LWC can use to ask whether a player has logged in; login check disabled for it.");
                continue;
            }

            check = resolved;
            pluginName = name;
            active = Boolean.TRUE;
            log("Login plugin " + name + " found: protections are only usable after a player has logged in.");
            return;
        }
    }

    /**
     * Build the check for a given login plugin
     *
     * @param name the plugin name
     * @return the check, or null if this build of the plugin cannot be asked
     */
    private static Check resolveCheck(String name) {
        try {
            if (name.equals("AuthMe")) {
                // AuthMe 5.x (1.8+): fr.xephi.authme.api.v3.AuthMeApi
                //     AuthMeApi.getInstance().isAuthenticated(Player)
                try {
                    final Class<?> api = Class.forName("fr.xephi.authme.api.v3.AuthMeApi");
                    final Object instance = api.getMethod("getInstance").invoke(null);

                    if (instance != null) {
                        final Method isAuthenticated = api.getMethod("isAuthenticated", Player.class);

                        return new Check() {
                            public boolean isAuthenticated(Player player) throws Exception {
                                return Boolean.TRUE.equals(isAuthenticated.invoke(instance, player));
                            }
                        };
                    }
                } catch (ClassNotFoundException notModern) {
                    // fall through to the API of the 1.7.10 era build
                }

                // AuthMe 3.x, the line that actually runs on 1.7.10:
                //     fr.xephi.authme.api.API#isAuthenticated(Player), static
                final Class<?> legacy = Class.forName("fr.xephi.authme.api.API");
                final Method legacyIsAuthenticated = legacy.getMethod("isAuthenticated", Player.class);

                return new Check() {
                    public boolean isAuthenticated(Player player) throws Exception {
                        return Boolean.TRUE.equals(legacyIsAuthenticated.invoke(null, player));
                    }
                };
            }

            if (name.equals("LoginSecurity")) {
                // LoginSecurity: LoginSecurity.getSessionManager()
                //     .getPlayerSession(Player).isLoggedIn()
                final Class<?> pluginClass = Class.forName("com.lenis0012.bukkit.loginsecurity.LoginSecurity");
                final Method getSessionManager = pluginClass.getMethod("getSessionManager");
                final Object sessionManager = getSessionManager.invoke(null);

                if (sessionManager == null) {
                    return null;
                }

                final Method getPlayerSession = sessionManager.getClass().getMethod("getPlayerSession", Player.class);

                return new Check() {
                    public boolean isAuthenticated(Player player) throws Exception {
                        Object session = getPlayerSession.invoke(sessionManager, player);

                        if (session == null) {
                            return false;
                        }

                        Method isLoggedIn = session.getClass().getMethod("isLoggedIn");
                        return Boolean.TRUE.equals(isLoggedIn.invoke(session));
                    }
                };
            }
        } catch (Throwable ignored) {
            // class or method not present in this version - try the next one
        }

        return null;
    }

    private static void log(String message) {
        LWC lwc = LWC.getInstance();

        if (lwc != null) {
            lwc.log(message);
        } else {
            Bukkit.getLogger().info("[LWC] " + message);
        }
    }

}
