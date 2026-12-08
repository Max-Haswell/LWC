package com.griefcraft.model;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * A wrapper that outlived its player.
 * <p/>
 * <code>LWCPlayer</code> is a public <code>CommandSender</code> handed to API
 * hooks, scheduled tasks and other plugins. It stays reachable after the player
 * logged out (the cache drops it, but whoever holds a reference does not), and
 * every call then runs with <code>player == null</code>.
 * <p/>
 * This walks the public surface and calls each parameterless method that is
 * reachable that way, so the class cannot silently grow a new
 * <code>player.</code> dereference. Methods that need an argument, and the ones
 * whose only sensible answer is the underlying object, are listed below.
 */
public class DanglingWrapperTest {

    /**
     * Methods skipped on purpose: they need an argument, they return the
     * (null) player, or they are the ones a caller has to be able to see is
     * unusable.
     */
    private static final String[] SKIPPED = {
            "getBukkitPlayer",     // returns null, which is the answer
            "getPlayer",           // static factory, needs a Player
            "removePlayer",        // static, needs a Player
            "equals", "hashCode", "toString",
            "wait", "notify", "notifyAll", // Object's monitor methods, not LWC
    };

    @Test
    public void everyParameterlessMethodSurvivesAMissingPlayer() throws Exception {
        Constructor<LWCPlayer> constructor = LWCPlayer.class.getDeclaredConstructor(
                com.griefcraft.lwc.LWC.class, org.bukkit.entity.Player.class);
        constructor.setAccessible(true);

        LWCPlayer wrapper = constructor.newInstance(null, null);

        List<String> failures = new ArrayList<String>();

        for (Method method : LWCPlayer.class.getMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.getParameterTypes().length != 0) {
                continue;
            }

            if (isSkipped(method.getName())) {
                continue;
            }

            try {
                method.invoke(wrapper);
            } catch (java.lang.reflect.InvocationTargetException e) {
                failures.add(method.getName() + " -> " + e.getCause());
            }
        }

        assertTrue("these methods throw on a wrapper without a player: " + failures, failures.isEmpty());
    }

    @Test
    public void theGuardRefusesToPassOnNothing() {
        // sanity check on the fixture: the constructor really does accept null
        try {
            Constructor<LWCPlayer> constructor = LWCPlayer.class.getDeclaredConstructor(
                    com.griefcraft.lwc.LWC.class, org.bukkit.entity.Player.class);
            constructor.setAccessible(true);

            LWCPlayer wrapper = constructor.newInstance(null, null);

            assertTrue("getName() is allowed to answer null, but it must answer", wrapper.getName() == null);
        } catch (Exception e) {
            fail("could not build the fixture: " + e);
        }
    }

    private static boolean isSkipped(String name) {
        for (String skipped : SKIPPED) {
            if (skipped.equals(name)) {
                return true;
            }
        }

        return false;
    }
}
