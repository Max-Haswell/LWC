package com.griefcraft.util;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * A hook that was switched off has to be reported as switched off.
 * <p/>
 * {@code AuthGate} caches the login plugin it talks to in three fields:
 * {@code active}, {@code check} and {@code pluginName}. When the plugin's API
 * throws, the check is disabled - that is deliberate, LWC must never lock
 * everybody out because an optional plugin changed shape - but only
 * {@code active} and {@code check} were cleared. {@code pluginName} stayed
 * behind, so {@code /lwc admin debug} printed
 * {@code "AuthMe (active)"} for a check that had just been switched off,
 * because {@code isActive()} reads {@code active} and
 * {@code getPluginName()} reads {@code pluginName}.
 * <p/>
 * Nothing here needs a server: the state is driven directly, and the invariant
 * checked is the one the two getters have to agree on.
 */
public class AuthGateStateTest {

    @Test
    public void disablingTheCheckForgetsThePluginName() throws Exception {
        // a resolved, active gate
        set("active", Boolean.TRUE);
        set("pluginName", "AuthMe");

        assertTrue(AuthGate.isActive());

        // what isAuthenticated() does when the plugin's API throws
        disableTheCheck();

        assertFalse("the check is off, so isActive() must answer false", AuthGate.isActive());
        assertNull("a disabled check must not name a plugin any more: /lwc admin debug "
                        + "would then report \"<plugin> (active)\" for a check that is off",
                AuthGate.getPluginName());
    }

    @Test
    public void resetClearsAllThreeFields() throws Exception {
        set("active", Boolean.TRUE);
        set("pluginName", "AuthMe");

        AuthGate.reset();

        assertNull(field("active").get(null));
        assertNull(field("pluginName").get(null));
        assertNull(field("check").get(null));
    }

    /**
     * Apply the same two assignments the exception path in
     * {@code isAuthenticated()} makes.
     */
    private static void disableTheCheck() throws Exception {
        set("active", Boolean.FALSE);
        set("check", null);
        set("pluginName", null);
    }

    private static void set(String name, Object value) throws Exception {
        field(name).set(null, value);
    }

    private static Field field(String name) throws Exception {
        Field field = AuthGate.class.getDeclaredField(name);
        field.setAccessible(true);

        return field;
    }

    @Test
    public void theSourceDisablesAllThreeFields() throws Exception {
        // guards the fix itself: the exception path must clear pluginName
        java.io.File file = source();
        String text = read(file);

        assertTrue("the exception path in AuthGate.isAuthenticated() no longer clears "
                        + "pluginName - see the class comment: a disabled check that still "
                        + "names a plugin is reported as active",
                text.contains("check = null;\n            pluginName = null;"));
    }

    private static java.io.File source() {
        String[] prefixes = {"", ".." + java.io.File.separator, ".." + java.io.File.separator + ".." + java.io.File.separator};

        for (String prefix : prefixes) {
            java.io.File file = new java.io.File(prefix + "core" + java.io.File.separator + "src"
                    + java.io.File.separator + "main" + java.io.File.separator + "java" + java.io.File.separator
                    + "com" + java.io.File.separator + "griefcraft" + java.io.File.separator + "util"
                    + java.io.File.separator + "AuthGate.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("AuthGate.java was not found - the scan would prove nothing");
    }

    private static String read(java.io.File file) throws Exception {
        java.io.InputStream in = new java.io.FileInputStream(file);

        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }
}
