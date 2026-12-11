package com.griefcraft.scripting;

import com.griefcraft.scripting.event.LWCCommandEvent;
import org.junit.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * What one misbehaving module may cost the others, and how a module finds the
 * events it handles.
 * <p/>
 * {@code dispatchEvent()} ran its whole loop inside one {@code try}: the first
 * module that threw aborted the iteration, so every module behind it never saw
 * the event - for {@code ACCESS_REQUEST} that means "no other plugin may grant
 * this player access", for {@code SEND_LOCALE} every message after the first
 * failing one. {@code loadAll()} had the same shape for {@code load()}.
 * <p/>
 * {@code registerFastCache()} also collected the handler names from the
 * module's <i>direct</i> superclass: a module on an intermediate base class (a
 * plugin's own helper, or LWC's own {@code BaseFlagModule}) declared nothing
 * there and silently received no events at all.
 */
public class ModuleDispatchIsolationTest {

    /** A module that throws out of onCommand. */
    private static final class ThrowingModule extends JavaModule {
        @Override
        public void onCommand(LWCCommandEvent event) {
            throw new IllegalStateException("boom");
        }
    }

    /** A module that only records that it was reached. */
    private static final class RecordingModule extends JavaModule {
        private final List<String> seen = new ArrayList<String>();

        @Override
        public void onCommand(LWCCommandEvent event) {
            seen.add(event.getCommand());
        }
    }

    /** An intermediate base class that declares the handler. */
    private static class BaseHandlingModule extends JavaModule {
        @Override
        public void onCommand(LWCCommandEvent event) {
        }
    }

    /** A module that inherits its handler instead of declaring one. */
    private static final class DerivedModule extends BaseHandlingModule {
    }

    private static Method commandMethod() throws Exception {
        return Module.class.getMethod("onCommand", LWCCommandEvent.class);
    }

    @Test
    public void oneThrowingModuleDoesNotStopTheRest() {
        ModuleLoader loader = new ModuleLoader(null);
        ThrowingModule throwing = new ThrowingModule();
        RecordingModule recording = new RecordingModule();

        // the throwing module first: it is the one that used to end the loop
        loader.registerModule(null, throwing);
        loader.registerModule(null, recording);

        try {
            loader.dispatchEvent(new LWCCommandEvent(null, "test", new String[0]));
            fail("a module that throws is still reported to the caller");
        } catch (ModuleException expected) {
            // the caller keeps its "a module failed" contract
        }

        assertEquals("the module behind the failing one must still see the event", 1, recording.seen.size());
        assertEquals("test", recording.seen.get(0));
    }

    @Test
    public void anInheritedHandlerStillRegistersTheModule() throws Exception {
        ModuleLoader loader = new ModuleLoader(null);
        Method method = commandMethod();

        assertTrue("a handler declared by the module itself",
                loader.doesObjectOverrideMethod(new RecordingModule(), method));
        assertTrue("a handler inherited from an intermediate base class",
                loader.doesObjectOverrideMethod(new DerivedModule(), method));
        assertFalse("the empty handler of JavaModule itself",
                loader.doesObjectOverrideMethod(new JavaModule(), method));
    }
}
