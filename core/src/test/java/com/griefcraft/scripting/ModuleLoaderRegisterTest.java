package com.griefcraft.scripting;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Registering a module into a fast cache that lost its list.
 * <p/>
 * {@code fastModuleCache} is filled once, in the constructor, and
 * {@code registerFastCache()} did {@code fastModuleCache.get(event).add(module)}
 * on the answer. {@code shutdown()} clears the lists (it has to, that is what
 * stops the dispatch), so a loader that is used again after it - LWC reloading
 * its own instance, a plugin registering into a torn-down loader - threw a
 * {@link NullPointerException} out of {@code registerModule()}, i.e. out of the
 * caller's enable. The module was then not dispatched to at all, and the
 * exception read like a bug in the registering plugin.
 * <p/>
 * The bookkeeping below is the one in {@code ModuleLoader}, without a server.
 */
public class ModuleLoaderRegisterTest {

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
        private final Map<String, List<Module>> fastModuleCache = new HashMap<String, List<Module>>();

        private Loader() {
            fastModuleCache.put("COMMAND", new ArrayList<Module>());
            fastModuleCache.put("ACCESS", new ArrayList<Module>());
        }

        /** the fixed version */
        private void register(String event, Module module) {
            List<Module> modules = fastModuleCache.get(event);

            if (modules == null) {
                modules = new ArrayList<Module>(10);
                fastModuleCache.put(event, modules);
            }

            modules.add(module);
        }

        private void shutdown() {
            for (List<Module> modules : fastModuleCache.values()) {
                modules.clear();
            }
        }

        /** what it did before: the list was dereferenced as is */
        private void registerTheOldWay(String event, Module module) {
            fastModuleCache.get(event).add(module);
        }

        private List<Module> dispatched() {
            return fastModuleCache.get("COMMAND");
        }
    }

    @Test
    public void registeringAfterShutdownKeepsTheModuleDispatchable() {
        Loader loader = new Loader();
        FakeModule module = new FakeModule("economy");

        loader.shutdown();
        loader.register("COMMAND", module);

        assertNotNull("the list for COMMAND is missing again", loader.dispatched());
        assertEquals(1, loader.dispatched().size());
        assertSame(module, loader.dispatched().get(0));
    }

    @Test
    public void anEventWithoutAListGetsOne() {
        // clear() keeps the key, so the missing-entry case is the honest one for
        // an event the constructor did not know about (a new Event constant, or a
        // loader that was never populated)
        Loader loader = new Loader();
        loader.fastModuleCache.remove("ACCESS");

        loader.register("ACCESS", new FakeModule("create"));

        assertNotNull("registering created no list for the event", loader.fastModuleCache.get("ACCESS"));
        assertEquals(1, loader.fastModuleCache.get("ACCESS").size());
    }

    @Test
    public void theOldPathThrowsOnAMissingList() {
        Loader loader = new Loader();
        loader.fastModuleCache.remove("ACCESS");

        boolean threw = false;

        try {
            loader.registerTheOldWay("ACCESS", new FakeModule("create"));
        } catch (NullPointerException expected) {
            threw = true;
        }

        // the defect, reproduced: no module registered, an NPE for the caller
        assertTrue("registering into a cleared cache no longer throws", threw);
        assertNull("the module was not registered", loader.fastModuleCache.get("ACCESS"));
    }
}
