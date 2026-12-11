package com.griefcraft.listeners;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.LWCPlayer;
import com.griefcraft.scripting.JavaModule;
import com.griefcraft.scripting.event.LWCProtectionDestroyEvent;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.Locale;

public class LWCMCPCSupport extends JavaModule {

    /**
     * The shared multiplayer block id used by transport pipes
     */
    public static final int TRANSPORT_PIPE_ID = 166;

    /**
     * The LWC object
     */
    private LWC lwc;

    /**
     * A set of blacklisted players that are blocked from destroying any blocks protected by LWC. Mainly useful for MCPC
     * where mods can remove blocks and try to break the block by sending an event first (e.g turtle)
     */
    private final Set<String> blacklistedPlayers = new HashSet<String>();

    public LWCMCPCSupport(LWC lwc) {
        this.lwc = lwc;
        loadAndProcessConfig();
    }

    /**
     * Load and process the configuration
     */
    public void loadAndProcessConfig() {
        blacklistedPlayers.clear();

        for (String player : lwc.getConfiguration().getStringList("optional.blacklistedPlayers", new ArrayList<String>())) {
            blacklistedPlayers.add(player.toLowerCase(Locale.ROOT));
        }
    }

    /**
     * Called when a protection is destroyed
     *
     * @param event
     */
    public void onDestroyProtection(LWCProtectionDestroyEvent event) {
        if (event.isCancelled()) {
            return;
        }

        Player bPlayer = event.getPlayer();

        // The event carries a player whenever it comes from a real block break,
        // but it is a plain field: another module (or a plugin driving the
        // removal) can dispatch a destroy event without one, and wrapPlayer()
        // then answers null. getName() on it threw out of the dispatch.
        if (bPlayer == null) {
            return;
        }

        LWCPlayer player = lwc.wrapPlayer(bPlayer);

        if (player == null) {
            return;
        }

        String playerName = player.getName();

        // a wrapper whose Bukkit player is already gone looks exactly like this
        if (playerName == null) {
            return;
        }

        String lowerPlayerName = playerName.toLowerCase(Locale.ROOT);

        if (blacklistedPlayers.contains(lowerPlayerName)) {
            event.setCancelled(true);
            player.sendLocale("protection.accessdenied");
        }
    }

}
