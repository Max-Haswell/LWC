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

package com.griefcraft.bukkit;


import com.griefcraft.lwc.EconomyModule;
import com.griefcraft.lwc.LWC;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Logger;

public class LWCEconomyPlugin extends JavaPlugin {
    private Logger logger = Logger.getLogger("LWC-Economy");

    /**
     * Our server listener, listens for iConomy to be loaded
     */
    private Listener serverListener = null;

    /**
     * The LWC instance the module has been registered with.
     * <p/>
     * {@link #init()} is reached from two places - onEnable() when LWC is
     * already up, and the late listener when LWC loads afterwards - and nothing
     * serialised them. A plain boolean was wrong in both directions:
     * <ul>
     * <li>not enough, on its own: {@code /reload} runs LWC's onDisable() before
     * its onEnable(), and LWC rebuilds its module list from scratch, so the
     * module really does have to be registered again on the new instance.
     * Refusing to do it meant the shop silently stopped charging and the
     * discounts quietly disappeared until the server was restarted;</li>
     * <li>too coarse: the flag cannot tell "this LWC already has our module"
     * from "there is a new LWC that has none".</li>
     * </ul>
     * The instance itself answers both questions: registered with exactly the
     * LWC that is up now, or not.
     */
    private AtomicReference<LWC> hookedInto = new AtomicReference<LWC>();

    /**
     * Set while {@link #init()} is registering, so two threads cannot both see
     * "not registered yet" and add two copies to the same LWC.
     */
    private final ReentrantLock initLock = new ReentrantLock();

    public LWCEconomyPlugin() {
        serverListener = new LWCEconomyServerListener(this);
    }

    /**
     * Initialize LWC-iConomy
     */
    public void init() {
        // init() is also reached from the PluginEnableEvent listener, which fires
        // for every plugin the server enables; LWC's own instance is only there
        // once LWC has actually constructed it
        LWC lwc = LWC.getInstance();

        if (lwc == null || lwc.getModuleLoader() == null) {
            log("LWC is not ready yet, will hook in when it is");
            return;
        }

        initLock.lock();

        try {
            // already registered with *this* LWC: registering again would add a
            // second EconomyModule to the same module list, and the price would
            // be charged once per copy
            if (hookedInto.get() == lwc) {
                return;
            }

            lwc.getModuleLoader().registerModule(this, new EconomyModule(this));

            hookedInto.set(lwc);

            log("Hooked into LWC!");
        } finally {
            initLock.unlock();
        }
    }

    /**
     * Whether the economy module is registered with the LWC that is up now.
     * <p/>
     * Named differently from the inherited {@code JavaPlugin.isInitialized()},
     * which answers "this plugin has been enabled" and would have hidden the
     * question the listener actually asks.
     *
     * @return true if the module is registered with the current LWC
     */
    public boolean isHooked() {
        return hookedInto.get() != null && hookedInto.get() == LWC.getInstance();
    }

    public void onEnable() {
        // The listener is always registered, not only when LWC is missing right
        // now. Registering it in that else-branch alone meant the economy plugin
        // stopped caring after the first successful hook: LWC disabled and
        // enabled again (an /lwc reload, or a plugin manager reloading LWC)
        // clears LWC's module list, and nothing put our module back - the shop
        // silently stopped charging and no discount was ever applied again
        // until the whole server was restarted.
        getServer().getPluginManager().registerEvents(serverListener, this);

        Plugin lwc = getServer().getPluginManager().getPlugin("LWC");

        // "the plugin is there" is not "the plugin is enabled and its LWC object
        // exists": during startup the server can hand out the Plugin before
        // onEnable() of LWC has run, and init() then registered the module on a
        // half-built LWC (or on none at all)
        if (lwc != null && lwc.isEnabled()) {
            init();
        } else {
            log("Waiting for LWC to be enabled...");
        }
    }

    public void onDisable() {
        // LWC removes a disabled plugin's modules on PluginDisableEvent, but the
        // reference kept here would still say "registered with this LWC" - and a
        // re-enable (PlugMan, or any plugin manager reloading just this plugin)
        // then found the hook already in place and never registered anything.
        // The shop looked enabled and charged nothing.
        hookedInto.set(null);
    }

    private void log(String message) {
        logger.info("LWC-Economy: " + message);
    }

}
