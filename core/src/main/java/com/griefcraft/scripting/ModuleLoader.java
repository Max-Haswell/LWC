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

package com.griefcraft.scripting;


import com.griefcraft.lwc.LWC;
import com.griefcraft.lwc.LWCInfo;
import com.griefcraft.scripting.event.LWCAccessEvent;
import com.griefcraft.scripting.event.LWCBlockInteractEvent;
import com.griefcraft.scripting.event.LWCCommandEvent;
import com.griefcraft.scripting.event.LWCDropItemEvent;
import com.griefcraft.scripting.event.LWCEvent;
import com.griefcraft.scripting.event.LWCProtectionDestroyEvent;
import com.griefcraft.scripting.event.LWCProtectionInteractEvent;
import com.griefcraft.scripting.event.LWCProtectionRegisterEvent;
import com.griefcraft.scripting.event.LWCProtectionRegistrationPostEvent;
import com.griefcraft.scripting.event.LWCProtectionRemovePostEvent;
import com.griefcraft.scripting.event.LWCRedstoneEvent;
import com.griefcraft.scripting.event.LWCReloadEvent;
import com.griefcraft.scripting.event.LWCSendLocaleEvent;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

public class ModuleLoader {

    public enum Event {
        /**
         * Called when a module is loaded
         */
        LOAD(0),

        /**
         * Called when a module is unloaded
         */
        UNLOAD(0),

        /**
         * Called when a console or player issues a command
         */
        COMMAND(3),

        /**
         * Called when redstone is passed to a protection
         */
        REDSTONE(3),

        /**
         * Called when a protection is destroyed
         */
        DESTROY_PROTECTION(5),

        /**
         * Called when a valid protection is left clicked
         */
        INTERACT_PROTECTION(5),

        /**
         * Called when a block is left clicked
         */
        INTERACT_BLOCK(3),

        /**
         * Called before a protection is registered
         */
        REGISTER_PROTECTION(2),

        /**
         * Called when a protection needs to be checked if a player can access it
         */
        ACCESS_PROTECTION(2),

        /**
         * Called when a protection needs to be checked if a player can admin it
         */
        ADMIN_PROTECTION(2),

        /**
         * Called when a player drops an item
         */
        DROP_ITEM(3),

        /**
         * Called after a protection is registered
         */
        POST_REGISTRATION(1),

        /**
         * Called after a protection is confirmed to be set to be removed (cannot be cancelled here.)
         */
        POST_REMOVAL(1),

        /**
         * Called when a localized message is sent to a player (e.g lwc.accessdenied)
         */
        SEND_LOCALE(2),

        //
        ACCESS_REQUEST(),

        /**
         * Called when LWC's config is reloaded
         */
        RELOAD_EVENT;

        Event() {
        }

        Event(int arguments) {
            this.arguments = arguments;
        }

        public int getExpectedArguments() {
            return arguments;
        }

        /**
         * Expected amount of arguments (not counting the lwc object!)
         */
        int arguments;
    }

    private static Logger logger = Logger.getLogger("Loader");

    /**
     * The LWC instance this object belongs to
     */
    private LWC lwc;

    /**
     * Path to the root of the plugin's data (configs, locales, dumps).
     * <p/>
     * A server may rename the plugins folder or load the plugin from a sub
     * folder, so this is not final: {@link com.griefcraft.lwc.LWCPlugin} sets it
     * from the plugin's own data folder during startup. The literal is only the
     * fallback used before that happens.
     */
    public static String ROOT_PATH = "plugins/LWC/";

    /**
     * Map of loaded modules
     */
    private final Map<Plugin, List<MetaData>> pluginModules = Collections.synchronizedMap(new LinkedHashMap<Plugin, List<MetaData>>());

    /**
     * A cache used to get a list of modules for any given event. Reflection is used to find which events modules implement.
     * This was mainly added for backwards compatibility reasons (vs events to be individually registered). This still
     * achieves the same effect by using reflection.
     */
    private final Map<Event, List<Module>> fastModuleCache = new HashMap<Event, List<Module>>();

    /**
     * Toasty caches for doesObjectOverrideMethod
     */
    private final Map<String, Boolean> overrideCache = new HashMap<String, Boolean>();

    /**
     * Modules that were already reported as throwing in dispatchEvent(), keyed
     * by class name and event.
     * <p/>
     * A module that throws on every interaction would otherwise write one stack
     * trace per click into the log. The failure is still thrown to the caller
     * every time; only the log line is written once.
     */
    private final Set<String> reportedFailures = Collections.synchronizedSet(new HashSet<String>());

    public ModuleLoader(LWC lwc) {
        this.lwc = lwc;
        populateFastModuleCache();
    }

    /**
     * Populate the fast module cache
     */
    private void populateFastModuleCache() {
        for (Event event : Event.values()) {
            fastModuleCache.put(event, new ArrayList<Module>(10));
        }
    }

    /**
     * Register a module into the fast cache
     * @param module
     */
    private void registerFastCache(Module module) {
        // The methods that are possible to implement.
        //
        // The interface's own methods, not those of the module's direct
        // superclass: a module that sits on an intermediate base class (a
        // plugin's own helper between JavaModule and the module, or a module
        // that implements Module without extending JavaModule at all) has a
        // superclass that declares no handlers, so the loop below registered
        // nothing and the module silently received no events.
        Method[] methods = Module.class.getDeclaredMethods();

        // Now check each method to see if the module implements it
        for (Method method : methods) {
            boolean doesOverride = doesObjectOverrideMethod(module, method);

            // It does override it! Add it to the fast cache o/
            if (doesOverride) {
                // But adding it to the fast cache isn't so easy, we need the event object
                Class<?>[] parameters = method.getParameterTypes();

                // If it's not 1 we have a method we do not want
                if (parameters.length != 1) {
                    continue;
                }

                // Start comparing on the parameter to find the event type
                Event event = null;
                Class<?> parameter = parameters[0];

                if (parameter == LWCAccessEvent.class) {
                    event = Event.ACCESS_REQUEST;
                } else if (parameter == LWCBlockInteractEvent.class) {
                    event = Event.INTERACT_BLOCK;
                } else if (parameter == LWCCommandEvent.class) {
                    event = Event.COMMAND;
                } else if (parameter == LWCDropItemEvent.class) {
                    event = Event.DROP_ITEM;
                } else if (parameter == LWCProtectionDestroyEvent.class) {
                    event = Event.DESTROY_PROTECTION;
                } else if (parameter == LWCProtectionInteractEvent.class) {
                    event = Event.INTERACT_PROTECTION;
                } else if (parameter == LWCProtectionRegisterEvent.class) {
                    event = Event.REGISTER_PROTECTION;
                } else if (parameter == LWCProtectionRemovePostEvent.class) {
                    event = Event.POST_REMOVAL;
                } else if (parameter == LWCProtectionRegistrationPostEvent.class) {
                    event = Event.POST_REGISTRATION;
                } else if (parameter == LWCSendLocaleEvent.class) {
                    event = Event.SEND_LOCALE;
                } else if (parameter == LWCRedstoneEvent.class) {
                    event = Event.REDSTONE;
                } else if (parameter == LWCReloadEvent.class) {
                    event = Event.RELOAD_EVENT;
                }

                // ok!
                if (event != null) {
                    List<Module> modules = fastModuleCache.get(event);

                    // the cache is only filled in the constructor, but shutdown()
                    // clears the lists and a loader that is reused after it (or a
                    // cache keyed by an Event this loop does not know) answers
                    // null: dereferencing that threw out of registerModule(), i.e.
                    // out of the plugin that was being registered, and the module
                    // never saw a single event. Creating the list keeps the module
                    // reachable for dispatchEvent() as well.
                    if (modules == null) {
                        modules = new ArrayList<Module>(10);
                        fastModuleCache.put(event, modules);
                    }

                    modules.add(module);
                }
            }
        }
    }

    /**
     * Check if a method overrides a method using reflection. This method uses a cache for constant access after
     * the caches are warm and toasty.
     * <p/>
     * This assumes the object is overriding JavaModule
     *
     * @param object
     * @param method
     * @return
     */
    public boolean doesObjectOverrideMethod(Object object, Method method) {
        if (object == null) {
            throw new IllegalArgumentException("Object cannot be null");
        }
        if (method == null) {
            throw new IllegalArgumentException("Method cannot be null");
        }
        String methodName = method.getName();

        // the full class name, not the simple one: two plugins may each ship a
        // "HistoryModule"/"FlyModule" in their own package, and sharing an entry
        // meant one of them was told it overrides a method it never declared
        String cacheKey = object.getClass().getName() + "#" + methodName;

        // Check the cache
        if (overrideCache.containsKey(cacheKey)) {
            return overrideCache.get(cacheKey);
        }

        // Does it actually override the method?
        //
        // The whole hierarchy is walked, not just the concrete class: a module
        // that inherits its handler from an intermediate base class (the usual
        // shape for a plugin's own helpers, or LWC's own BaseFlagModule) did not
        // declare it, so the module was never registered for that event.
        // The default is the empty handler of JavaModule / Module, so a class
        // that still points at those does not override anything.
        boolean result = false;

        for (Class<?> type = object.getClass(); type != null && type != Object.class
                && type != JavaModule.class && type != Module.class; type = type.getSuperclass()) {
            for (Method declaredMethod : type.getDeclaredMethods()) {
                if (declaredMethod.getName().equals(methodName)) {
                    result = true;
                    break;
                }
            }

            if (result) {
                break;
            }
        }

        overrideCache.put(cacheKey, result);
        return result;
    }

    /**
     * Dispatch an event
     *
     * @param event
     */
    public void dispatchEvent(LWCEvent event) {
        if (event == null) {
            return;
        }

        List<Module> modules = fastModuleCache.get(event.getEventType());

        if (modules == null) {
            return;
        }

        Event type = event.getEventType();

        // Snapshot the list before iterating: a module is allowed to register or
        // remove modules while it handles the event, and every other event
        // handler of this loader iterates the same live ArrayList.
        Module[] snapshot = modules.toArray(new Module[modules.size()]);

        // A module that throws used to abort the loop: every module after it
        // never saw the event, which for ACCESS_REQUEST means "no other plugin
        // may grant this player access" and for SEND_LOCALE means every message
        // after the first failing one. The failure is still reported - the
        // callers rely on ModuleException to say so - but only after the rest of
        // the modules have handled the event.
        Throwable failure = null;

        for (Module module : snapshot) {
            if (module == null) {
                continue;
            }

            try {
                dispatchTo(module, type, event);
            } catch (Throwable throwable) {
                if (failure == null) {
                    failure = throwable;
                }

                String key = module.getClass().getName() + "#" + type;

                if (reportedFailures.add(key)) {
                    logger.severe("LWC module " + module.getClass().getName()
                            + " threw an uncaught exception while handling " + type + " (reported once): " + throwable);
                }
            }
        }

        if (failure != null) {
            throw new ModuleException("LWC Module threw an uncaught exception! LWC version: " + LWCInfo.FULL_VERSION, failure);
        }
    }

    /**
     * Hand an event to one module
     *
     * @param module the module
     * @param type   the event type
     * @param event  the event
     */
    private void dispatchTo(Module module, Event type, LWCEvent event) {
        if (type == Event.INTERACT_PROTECTION) {
            module.onProtectionInteract((LWCProtectionInteractEvent) event);
        } else if (type == Event.INTERACT_BLOCK) {
            module.onBlockInteract((LWCBlockInteractEvent) event);
        } else if (type == Event.SEND_LOCALE) {
            module.onSendLocale((LWCSendLocaleEvent) event);
        } else if (type == Event.ACCESS_REQUEST) {
            module.onAccessRequest((LWCAccessEvent) event);
        } else if (type == Event.COMMAND) {
            module.onCommand((LWCCommandEvent) event);
        } else if (type == Event.DROP_ITEM) {
            module.onDropItem((LWCDropItemEvent) event);
        } else if (type == Event.DESTROY_PROTECTION) {
            module.onDestroyProtection((LWCProtectionDestroyEvent) event);
        } else if (type == Event.REGISTER_PROTECTION) {
            module.onRegisterProtection((LWCProtectionRegisterEvent) event);
        } else if (type == Event.POST_REMOVAL) {
            module.onPostRemoval((LWCProtectionRemovePostEvent) event);
        } else if (type == Event.POST_REGISTRATION) {
            module.onPostRegistration((LWCProtectionRegistrationPostEvent) event);
        } else if (type == Event.REDSTONE) {
            module.onRedstone((LWCRedstoneEvent) event);
        } else if (type == Event.RELOAD_EVENT) {
            module.onReload((LWCReloadEvent) event);
        }
    }

    /**
     * Shutdown the plugin loader
     *
     * @todo broadcast UNLOAD
     */
    public void shutdown() {
        synchronized (pluginModules) {
            pluginModules.clear();

            // the dispatch cache holds the module objects themselves. Clearing
            // only the per-plugin map left every module reachable and - worse -
            // still dispatched to: dispatchEvent() iterates fastModuleCache, so a
            // torn down LWC (a reload, a disable/enable cycle) answered events
            // through the modules of the previous instance, with its closed
            // database and its stale cache. The override cache goes with them,
            // it is keyed by class name and was never invalidated either.
            for (List<Module> modules : fastModuleCache.values()) {
                modules.clear();
            }

            overrideCache.clear();
            reportedFailures.clear();
        }
    }

    /**
     * Load all of the modules not marked as loaded
     */
    public void loadAll() {
        // Ensure LWC is at the head of the list
        synchronized (pluginModules) {
            Map<Plugin, List<MetaData>> newMap = new LinkedHashMap<Plugin, List<MetaData>>();

            // Add LWC. get() answers null when nothing was ever registered for
            // the plugin (an LWC that failed early, or registerModule() called
            // with a different plugin object); putting that null into the map
            // made the loop below dereference it, i.e. the whole module list was
            // never loaded and every event was dispatched to nothing.
            List<MetaData> own = pluginModules.get(lwc.getPlugin());

            if (own != null) {
                newMap.put(lwc.getPlugin(), own);
            }

            // Add the rest
            newMap.putAll(pluginModules);

            // Clear the old map
            pluginModules.clear();

            // Add the new values in
            pluginModules.putAll(newMap);
        }

        for (List<MetaData> modules : pluginModules.values()) {
            if (modules == null) {
                continue;
            }

            for (MetaData metaData : modules) {
                if (metaData == null || metaData.isLoaded() || metaData.getModule() == null) {
                    continue;
                }

                // One module that throws out of load() used to abort the loop:
                // every module registered after it was never loaded at all, with
                // no line in the log that said which one was skipped. The failing
                // module is still marked as loaded, because retrying it on every
                // reload would take the same modules down again.
                try {
                    metaData.getModule().load(lwc);
                } catch (Throwable throwable) {
                    logger.severe("LWC module " + metaData.getModule().getClass().getName()
                            + " failed to load: " + throwable);
                }

                metaData.trigger();
            }
        }
    }

    /**
     * Get the first module represented by a class
     *
     * @param clazz
     * @return
     */
    public Module getModule(Class<? extends Module> clazz) {
        // called from the /lwc setup commands, which then cast and dereference
        // the answer: walking a null list (see loadAll()) or a null entry used
        // to throw out of the command instead of answering "not registered"
        for (List<MetaData> modules : pluginModules.values()) {
            if (modules == null) {
                continue;
            }

            for (MetaData metaData : modules) {
                if (metaData == null || metaData.getModule() == null) {
                    continue;
                }

                Module module = metaData.getModule();

                if (module.getClass() == clazz) {
                    return module;
                }
            }
        }

        return null;
    }

    /**
     * Not intended to be used a lot -- use sparingly!
     * The map returned is NOT modifiable.
     *
     * @return the registered modules
     */
    public Map<Plugin, List<MetaData>> getRegisteredModules() {
        return Collections.unmodifiableMap(pluginModules);
    }

    /**
     * @return the number of registered modules
     */
    public int getModuleCount() {
        int count = 0;

        for (List<MetaData> modules : pluginModules.values()) {
            if (modules != null) {
                count += modules.size();
            }
        }

        return count;
    }

    /**
     * Register a module for a plugin
     *
     * @param plugin
     * @param module
     */
    public void registerModule(Plugin plugin, Module module) {
        if (module == null) {
            // a null module has no class to reflect on: registerFastCache()
            // dereferenced it below and the exception climbed out of whichever
            // plugin was registering, i.e. out of LWC's own startup
            return;
        }

        // look the list up for every plugin, including the null key: LWC
        // registers its own core modules under `plugin`, but a module registered
        // with a null key before that used to be dropped on the floor
        List<MetaData> modules = pluginModules.get(plugin);

        if (modules == null) {
            modules = new ArrayList<MetaData>();
        }

        MetaData metaData = new MetaData(module);
        modules.add(metaData);
        pluginModules.put(plugin, modules);

        // Populate the fast cache
        registerFastCache(module);
    }

    /**
     * Remove the modules for a plugin
     * <p/>
     * The fast cache holds the very same module objects and is what
     * {@link #dispatchEvent(LWCEvent)} iterates, so removing only the list above
     * did nothing at all: a plugin that was disabled (or reloaded) kept
     * receiving every event, with its old state and its old classes still
     * loaded. That was the whole point of removeModules() - the server fires
     * PluginDisableEvent for exactly this.
     *
     * @param plugin the plugin whose modules are being removed
     */
    public void removeModules(Plugin plugin) {
        List<MetaData> removed = pluginModules.remove(plugin);

        if (removed == null) {
            return;
        }

        for (MetaData metaData : removed) {
            Module module = metaData.getModule();

            for (List<Module> modules : fastModuleCache.values()) {
                // identity check: two modules of the same class are different
                // objects, and only this exact instance is going away
                for (int i = modules.size() - 1; i >= 0; i--) {
                    if (modules.get(i) == module) {
                        modules.remove(i);
                    }
                }
            }
        }
    }

}
