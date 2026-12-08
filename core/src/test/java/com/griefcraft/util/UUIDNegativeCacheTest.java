package com.griefcraft.util;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Set;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * A negative cache may only remember answers that were actually negative.
 * <p/>
 * {@code UUIDRegistry.getUUID()} resolves a name through the Mojang API and
 * remembers names it could not resolve in {@code unresolvedNames}, so a large
 * {@code /cmodify} or a migration does not ask about the same unknown name over
 * and over.
 * <p/>
 * The exception path used to feed that cache as well. Mojang being unreachable,
 * rate limiting the server (HTTP 429) or a read timeout therefore disabled the
 * player for the rest of the server's uptime: every later lookup answered null,
 * so their UUID-owned protections were reported as "not found" by
 * {@code /lwc admin find}, {@code /lwc admin purge} and the limits module. Only
 * an answer that says "this account does not exist" may be remembered.
 * <p/>
 * The test drives the real method with no network reachable: with online mode
 * off and no account server available, the call fails, and the name must not
 * become permanently unresolved.
 */
public class UUIDNegativeCacheTest {

    @Test
    public void aFailedLookupIsNotRemembered() throws Exception {
        Set<String> unresolved = unresolvedNames();
        unresolved.clear();

        String name = "NegativeCacheTest" + System.nanoTime();

        // online mode is not enabled in the test runtime, so the call goes
        // through OfflinePlayer/UUIDFetcher and cannot resolve this name
        UUIDRegistry.getUUID(name);

        assertFalse("a lookup that could not reach the account servers must not be "
                        + "remembered as 'this player does not exist' - one network "
                        + "hiccup would then hide the player until a restart",
                unresolved.contains(name.toLowerCase()));
    }

    @Test
    public void updateCacheClearsAPreviousMiss() throws Exception {
        Set<String> unresolved = unresolvedNames();
        unresolved.clear();

        String name = "Recovered" + System.nanoTime();
        unresolved.add(name.toLowerCase());

        assertTrue(unresolved.contains(name.toLowerCase()));

        UUIDRegistry.updateCache(java.util.UUID.randomUUID(), name);

        assertFalse("a player that was resolved later must leave the negative cache, "
                        + "otherwise the lookup still answers null",
                unresolved.contains(name.toLowerCase()));
    }

    /**
     * The private negative cache, reached by reflection: it is an implementation
     * detail no other class may depend on.
     */
    @SuppressWarnings("unchecked")
    private static Set<String> unresolvedNames() throws Exception {
        Field field = UUIDRegistry.class.getDeclaredField("unresolvedNames");
        field.setAccessible(true);

        Object value = field.get(null);

        assertTrue("unresolvedNames must still be a Set", value instanceof Set);

        // the guard is pointless if the field is gone
        Method getUUID = UUIDRegistry.class.getMethod("getUUID", String.class);
        assertTrue(getUUID != null);

        return (Set<String>) value;
    }
}
