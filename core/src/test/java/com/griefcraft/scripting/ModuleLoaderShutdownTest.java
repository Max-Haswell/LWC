package com.griefcraft.scripting;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * What {@code shutdown()} has to do with the dispatch caches, and what
 * {@code loadAll()} does with a plugin that registered nothing.
 * <p/>
 * {@code dispatchEvent()} iterates {@code fastModuleCache}, not the per-plugin
 * map. Clearing only the latter on shutdown left every module of the torn-down
 * instance reachable and still receiving events - with its closed database -
 * and the override cache (keyed by class name) survived the reload as well.
 * Separately, {@code loadAll()} put {@code pluginModules.get(lwc.getPlugin())}
 * into the new map unconditionally: a null there made the loader loop dereference
 * null, so no module was ever loaded and every event was dispatched to nothing.
 */
public class ModuleLoaderShutdownTest {

    private static final class FakeModule extends JavaModule {
        private final String name;

        private FakeModule(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** ModuleLoader's bookkeeping, without a server. */
    private static final class Loader {
        private final Map<Object, List<MetaData>> pluginModules = new HashMap<Object, List<MetaData>>();
        private final Map<String, List<Module>> fastModuleCache = new HashMap<String, List<Module>>();
        private final Map<String, Boolean> overrideCache = new HashMap<String, Boolean>();
        private final List<String> loaded = new ArrayList<String>();

        private Loader() {
            fastModuleCache.put("COMMAND", new ArrayList<Module>());
        }

        private void register(Object plugin, Module module) {
            List<MetaData> modules = pluginModules.get(plugin);

            if (modules == null) {
                modules = new ArrayList<MetaData>();
            }

            modules.add(new MetaData(module));
            pluginModules.put(plugin, modules);
            fastModuleCache.get("COMMAND").add(module);
            overrideCache.put(module.getClass().getName() + "#onCommand", Boolean.TRUE);
        }

        /** the fixed version */
        private void shutdown() {
            pluginModules.clear();

            for (List<Module> modules : fastModuleCache.values()) {
                modules.clear();
            }

            overrideCache.clear();
        }

        /** what it did before: only the per-plugin map was cleared */
        private void shutdownTheOldWay() {
            pluginModules.clear();
        }

        /** the fixed version: a plugin that never registered is left out */
        private void loadAllFixed(Object ownPlugin) {
            Map<Object, List<MetaData>> newMap = new java.util.LinkedHashMap<Object, List<MetaData>>();
            List<MetaData> own = pluginModules.get(ownPlugin);

            if (own != null) {
                newMap.put(ownPlugin, own);
            }

            newMap.putAll(pluginModules);
            pluginModules.clear();
            pluginModules.putAll(newMap);

            for (List<MetaData> modules : pluginModules.values()) {
                if (modules == null) {
                    continue;
                }

                for (MetaData metaData : modules) {
                    if (metaData != null && !metaData.isLoaded()) {
                        loaded.add(metaData.getModule().toString());
                        metaData.trigger();
                    }
                }
            }
        }

        private List<Module> dispatched() {
            return fastModuleCache.get("COMMAND");
        }
    }

    @Test
    public void shutdownStopsDispatching() {
        Loader loader = new Loader();
        loader.register("lwc-plugin", new FakeModule("create"));
        loader.register("economy", new FakeModule("economy"));

        loader.shutdown();

        assertTrue(loader.dispatched().isEmpty());
        assertTrue(loader.overrideCache.isEmpty());
        assertTrue(loader.pluginModules.isEmpty());
    }

    @Test
    public void theOldShutdownKeptDispatching() {
        Loader loader = new Loader();
        FakeModule module = new FakeModule("create");
        loader.register("lwc-plugin", module);

        loader.shutdownTheOldWay();

        // the defect, reproduced: the module is unreachable from the map every
        // command reads, and still gets every single event
        assertEquals(1, loader.dispatched().size());
        assertTrue(loader.dispatched().contains(module));
        assertFalse(loader.overrideCache.isEmpty());
    }

    @Test
    public void loadAllLoadsRegisteredModules() {
        Loader loader = new Loader();
        loader.register("lwc-plugin", new FakeModule("create"));
        loader.register("economy", new FakeModule("economy"));

        loader.loadAllFixed("lwc-plugin");

        assertEquals(2, loader.loaded.size());
        assertTrue(loader.loaded.contains("create"));
        assertTrue(loader.loaded.contains("economy"));
    }

    @Test
    public void loadAllSurvivesAPluginThatRegisteredNothing() {
        Loader loader = new Loader();
        loader.register("economy", new FakeModule("economy"));

        // lwc's own plugin key has no entry: the old code put a null into the
        // map and the loop below never ran
        loader.loadAllFixed("lwc-plugin");

        assertEquals(1, loader.loaded.size());
        assertEquals("economy", loader.loaded.get(0));
        assertFalse(loader.pluginModules.containsKey("lwc-plugin"));
    }
}
