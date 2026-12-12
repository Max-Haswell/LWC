package com.griefcraft.util;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.Assert.assertTrue;

/**
 * The fields the login hook and the update check share across threads are
 * {@code volatile}.
 * <p/>
 * Both classes cache a resolution that is written on one thread and read on
 * another without a lock on the reading side:
 * <ul>
 * <li>{@code AuthGate} resolves its login plugin under the class lock
 * ({@code resolve()} is {@code synchronized}) and clears the resolution from the
 * server thread when the plugin's API throws, while {@code isActive()} /
 * {@code isAuthenticated()} / {@code getPluginName()} read the three fields with
 * no lock at all. Three plain statics also let a reader pair the new
 * {@code active} with a stale {@code check} or a stale {@code pluginName} - which
 * is the pair {@code /lwc admin debug} prints;</li>
 * <li>{@code Updater.checked} is set by the startup task and by the async half of
 * {@code /lwc admin version}, and read on the main thread by that same command to
 * decide whether the cached answer may be used. A stale {@code false} starts
 * another HTTP request - five second connect timeout plus five second read
 * timeout - on every invocation.</li>
 * </ul>
 * The check is on the declarations, because the defect is the missing keyword and
 * there is nothing to observe without a running server.
 */
public class SharedStateVisibilityTest {

    @Test
    public void authGateFieldsAreVolatile() throws Exception {
        assertTrue("AuthGate.active must be volatile: resolve() writes it under the class lock and "
                        + "isActive() reads it without one",
                Modifier.isVolatile(modifiersOf(AuthGate.class, "active")));

        assertTrue("AuthGate.check must be volatile: it is read together with active",
                Modifier.isVolatile(modifiersOf(AuthGate.class, "check")));

        assertTrue("AuthGate.pluginName must be volatile: getPluginName() reads it without a lock",
                Modifier.isVolatile(modifiersOf(AuthGate.class, "pluginName")));
    }

    @Test
    public void theUpdateCheckFlagIsVolatile() throws Exception {
        assertTrue("Updater.checked must be volatile: the check runs on an async task and "
                        + "hasChecked() is read on the main thread",
                Modifier.isVolatile(modifiersOf(Updater.class, "checked")));
    }

    private static int modifiersOf(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);

        return field.getModifiers();
    }
}
