package com.griefcraft.model;

import org.junit.Test;

import java.util.concurrent.ConcurrentHashMap;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The actions of a player, and what happens around a missing one.
 * <p/>
 * Two things are covered here:
 * <ul>
 * <li>{@code removeAction(getAction(name))} is the way the fix module removes
 * its action, and {@code getAction()} answers null once the action is gone: the
 * dereference of that null threw an NPE out of a click handler. A null action
 * (or one without a name) is now ignored instead.</li>
 * <li>The action and mode maps are written from the main thread and read by
 * async tasks and by plugins calling the LWC API while the same LWCPlayer is
 * shared through the player cache. They are plain HashMaps, and a read during a
 * resize answers null - i.e. an action the player just set is silently gone.
 * The fields are checked by reflection because there is no way to see a lost
 * write from a single-threaded test.</li>
 * </ul>
 */
public class LWCPlayerActionsTest {

    private static LWCPlayer player() {
        // nothing under test asks the player for its name or uuid
        return new LWCPlayer(null, null);
    }

    private static Action action(String name) {
        Action action = new Action();
        action.setName(name);

        return action;
    }

    @Test
    public void removingAMissingActionDoesNotThrow() {
        LWCPlayer player = player();

        // exactly what the fix module does: player.removeAction(player.getAction("fix"))
        assertFalse(player.removeAction(player.getAction("fix")));
    }

    @Test
    public void removingANullActionDoesNotThrow() {
        assertFalse(player().removeAction(null));
    }

    @Test
    public void removingAnActionWithoutANameDoesNotThrow() {
        assertFalse(player().removeAction(new Action()));
    }

    @Test
    public void addingANullActionIsIgnored() {
        LWCPlayer player = player();

        assertFalse(player.addAction(null));
        assertTrue(player.getActionNames().isEmpty());
    }

    @Test
    public void addingAnActionWithoutANameIsIgnored() {
        LWCPlayer player = player();

        // a nameless action used to be stored under the null key, where nothing
        // could ever look it up
        assertFalse(player.addAction(new Action()));
        assertTrue(player.getActionNames().isEmpty());
    }

    @Test
    public void aregularActionStillWorks() {
        LWCPlayer player = player();
        Action action = action("create");
        action.setData("private");

        assertTrue(player.addAction(action));
        assertTrue(player.hasAction("create"));
        assertTrue(player.removeAction(player.getAction("create")));
        assertNull("the action was removed", player.getAction("create"));
    }

    @Test
    public void theActionStoreIsThreadSafe() throws Exception {
        // see the class doc: a shared wrapper with non-concurrent maps loses
        // actions under concurrent access, and there is no single-threaded way
        // to observe it
        assertTrue(packageField("actions") instanceof ConcurrentHashMap);
    }

    @Test
    public void theModeStoreIsThreadSafe() throws Exception {
        assertTrue(packageField("modes") instanceof ConcurrentHashMap);
    }

    private static Object packageField(String name) throws Exception {
        java.lang.reflect.Field field = LWCPlayer.class.getDeclaredField(name);
        field.setAccessible(true);

        return field.get(player());
    }

    @Test
    public void theAccessibleProtectionSetIsThreadSafe() throws Exception {
        // it is filled by the create module and read by access checks that can
        // run off the main thread
        Object set = packageField("accessibleProtections");

        assertTrue(set instanceof java.util.Set);
        assertTrue(set.getClass().getName(), isConcurrent((java.util.Set<?>) set));
    }

    private static boolean isConcurrent(java.util.Set<?> set) {
        try {
            set.add(null);
        } catch (NullPointerException e) {
            // ConcurrentHashMap-backed sets reject null
            return true;
        } catch (UnsupportedOperationException e) {
            return false;
        }

        set.remove(null);
        return false;
    }
}
