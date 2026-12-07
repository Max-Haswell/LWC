package org.mcstats;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;

/**
 * Minimal drop-in replacement for the (long dead) MCStats "Metrics" library.
 * <p/>
 * The original library is no longer available from any Maven repository, so LWC
 * ships this tiny stub instead. It keeps the public API that LWC uses, so LWC
 * still builds offline, and it never talks to the network.
 */
public class Metrics {

    private final Plugin plugin;

    public Metrics(Plugin plugin) {
        this.plugin = plugin;
    }

    public Graph createGraph(String name) {
        return new Graph();
    }

    public void start() throws IOException {
        // Metrics collection is disabled: mcstats.org has been offline since 2016
        plugin.getLogger().fine("Metrics disabled (mcstats.org is no longer available)");
    }

    /**
     * A single graph of the original API. Kept for source compatibility.
     */
    public static class Graph {

        public void addPlotter(Plotter plotter) {
            // no-op
        }
    }

    /**
     * A plotter of the original API. Kept for source compatibility.
     */
    public static abstract class Plotter {

        private final String name;

        public Plotter(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }

        public abstract int getValue();
    }

    /**
     * Convenience accessor used by some plugins.
     */
    public static YamlConfiguration getConfig() {
        return null;
    }

    /**
     * The server this stub belongs to, if any.
     */
    public Plugin getPlugin() {
        return plugin;
    }

    /**
     * Bukkit is only referenced so that callers can rely on this class loading
     * inside a running server (it never queries the network).
     */
    public static boolean isBukkitAvailable() {
        try {
            return Bukkit.getServer() != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
