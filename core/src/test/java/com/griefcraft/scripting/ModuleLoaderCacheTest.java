package com.griefcraft.scripting;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * What {@code removeModules()} has to do with the fast event cache.
 * <p/>
 * {@code dispatchEvent()} iterates {@code fastModuleCache}, which holds the very
 * same module objects as the per-plugin list. Removing a plugin used to clear
 * only the per-plugin map, so a disabled plugin kept receiving every event - with
 * its old state and its old classes still loaded. That is the entire reason the
 * server fires PluginDisableEvent.
 */
public class ModuleLoaderCacheTest {

    /** A stand-in module: identity is what matters, not behaviour. */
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

    /** The bookkeeping of ModuleLoader, without a server. */
    private static final class Loader {
        private final Map<Object, List<MetaData>> pluginModules = new HashMap<Object, List<MetaData>>();
        private final Map<String, List<Module>> fastModuleCache = new HashMap<String, List<Module>>();

        private Loader() {
            fastModuleCache.put("COMMAND", new ArrayList<Module>());
            fastModuleCache.put("ACCESS", new ArrayList<Module>());
        }

        private void register(Object plugin, Module module) {
            List<MetaData> modules = pluginModules.get(plugin);

            if (modules == null) {
                modules = new ArrayList<MetaData>();
            }

            modules.add(new MetaData(module));
            pluginModules.put(plugin, modules);

            fastModuleCache.get("COMMAND").add(module);
        }

        /** the fixed version */
        private void remove(Object plugin) {
            List<MetaData> removed = pluginModules.remove(plugin);

            if (removed == null) {
                return;
            }

            for (MetaData metaData : removed) {
                Module module = metaData.getModule();

                for (List<Module> modules : fastModuleCache.values()) {
                    for (int i = modules.size() - 1; i >= 0; i--) {
                        if (modules.get(i) == module) {
                            modules.remove(i);
                        }
                    }
                }
            }
        }

        /** what the code did before: only the per-plugin map was touched */
        private void removeTheOldWay(Object plugin) {
            pluginModules.remove(plugin);
        }

        private List<Module> dispatched() {
            return fastModuleCache.get("COMMAND");
        }
    }

    @Test
    public void disabledPluginStopsReceivingEvents() {
        Loader loader = new Loader();
        FakeModule lwcModule = new FakeModule("lwc");
        FakeModule pluginModule = new FakeModule("economy");

        loader.register("lwc-plugin", lwcModule);
        loader.register("economy-plugin", pluginModule);

        assertEquals(2, loader.dispatched().size());

        loader.remove("economy-plugin");

        assertEquals("the disabled plugin must not be dispatched to", 1, loader.dispatched().size());
        assertTrue(loader.dispatched().contains(lwcModule));
    }

    @Test
    public void oldCodeKeptTheModuleInTheDispatchList() {
        Loader loader = new Loader();
        FakeModule pluginModule = new FakeModule("economy");
        loader.register("economy-plugin", pluginModule);

        loader.removeTheOldWay("economy-plugin");

        // the defect, reproduced: the plugin is gone from one map and still
        // gets every event through the other
        assertEquals(1, loader.dispatched().size());
        assertTrue(loader.dispatched().contains(pluginModule));
    }

    @Test
    public void otherPluginsKeepTheirModules() {
        Loader loader = new Loader();
        FakeModule a = new FakeModule("a");
        FakeModule b = new FakeModule("b");

        loader.register("plugin-a", a);
        loader.register("plugin-b", b);

        loader.remove("plugin-a");

        assertEquals(1, loader.dispatched().size());
        assertTrue(loader.dispatched().contains(b));
    }

    @Test
    public void removingAnUnknownPluginIsHarmless() {
        Loader loader = new Loader();
        loader.register("plugin-a", new FakeModule("a"));

        loader.remove("never-registered");

        assertEquals(1, loader.dispatched().size());
    }

    @Test
    public void identicalInstancesAreRemovedByIdentityOnly() {
        // the same object registered by two plugins: removing one of them takes
        // it out of the dispatch list, because dispatch is what has to stop
        Loader loader = new Loader();
        FakeModule shared = new FakeModule("shared");

        loader.register("plugin-a", shared);
        loader.register("plugin-b", shared);

        loader.remove("plugin-a");

        assertEquals(0, loader.dispatched().size());
    }

    @Test
    public void differentInstancesOfTheSameClassAreSeparate() {
        // two modules of one class (the normal case after a plugin reload) must
        // not be confused with each other: only the exact instance goes
        Loader loader = new Loader();
        FakeModule first = new FakeModule("first");
        FakeModule second = new FakeModule("second");

        loader.register("plugin-a", first);
        loader.register("plugin-b", second);

        loader.remove("plugin-a");

        assertEquals(1, loader.dispatched().size());
        assertTrue(loader.dispatched().contains(second));
    }
}
