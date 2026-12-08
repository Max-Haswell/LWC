package com.griefcraft.model;

import org.junit.Test;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Moving a protection clears the block it cached.
 * <p/>
 * <code>getBlock()</code> remembers the Bukkit <code>Block</code> it looked up,
 * which is correct only for the coordinates the protection had at that moment.
 * The coordinates are changed while a protection is alive: when one half of a
 * protected double chest is destroyed, the listener moves the protection onto
 * the surviving half, and the admin rebuild / an API caller can move it too.
 * The cached block was never invalidated, so every <code>getBlock()</code>
 * afterwards - the destroy handler, the flag check, the free module - worked on
 * the block that is no longer protected.
 * <p/>
 * No server is needed: the cache is checked by setting the coordinates of a
 * protection whose world cannot be resolved (so no block is ever looked up) and
 * observing that the cached field is dropped.
 */
public class ProtectionBlockCacheTest {

    private static Protection protection() {
        Protection protection = new Protection();
        protection.setId(1);
        protection.setWorld("unloaded-world");
        protection.setX(10);
        protection.setY(64);
        protection.setZ(10);

        return protection;
    }

    @Test
    public void setXClearsTheCachedBlock() throws Exception {
        assertClearedBy("x", 20);
    }

    @Test
    public void setYClearsTheCachedBlock() throws Exception {
        assertClearedBy("y", 65);
    }

    @Test
    public void setZClearsTheCachedBlock() throws Exception {
        assertClearedBy("z", -3);
    }

    @Test
    public void setWorldClearsTheCachedBlock() throws Exception {
        Protection protection = protection();
        cache(protection, fakeBlock());

        protection.setWorld("another-world");

        assertNull("setWorld() kept the block of the old world", cache(protection, null));
    }

    @Test
    public void theCacheIsVolatile() throws Exception {
        // it is written on the main thread and read from async/redstone callers,
        // and the coordinate setters clear it from yet another one
        java.lang.reflect.Field field = Protection.class.getDeclaredField("cachedBlock");

        assertTrue("cachedBlock is not volatile, a clear can be missed by a reader",
                java.lang.reflect.Modifier.isVolatile(field.getModifiers()));
    }

    private static void assertClearedBy(String setter, int value) throws Exception {
        Protection protection = protection();
        cache(protection, fakeBlock());

        if ("x".equals(setter)) {
            protection.setX(value);
        } else if ("y".equals(setter)) {
            protection.setY(value);
        } else {
            protection.setZ(value);
        }

        assertNull("set" + setter.toUpperCase() + "() kept the block of the old coordinates",
                cache(protection, null));
    }

    /**
     * A Block that answers nothing: the field only has to hold a non-null Block
     * for the setters to have something to clear, and a real one cannot be built
     * without a running server.
     */
    private static Object fakeBlock() {
        return java.lang.reflect.Proxy.newProxyInstance(ProtectionBlockCacheTest.class.getClassLoader(),
                new Class[]{org.bukkit.block.Block.class}, new java.lang.reflect.InvocationHandler() {
                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                        throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    /**
     * Read or write the cached block by reflection: it is private, and setting
     * it is the only way to simulate "a block was looked up earlier" without a
     * running server.
     */
    private static Object cache(Protection protection, Object value) throws Exception {
        java.lang.reflect.Field field = Protection.class.getDeclaredField("cachedBlock");
        field.setAccessible(true);

        if (value != null) {
            // a stand-in for "a block was looked up earlier": the field only has
            // to be non-null for the setters to have something to clear, and a
            // real Bukkit Block cannot be built without a server
            field.set(protection, value);
        }

        return field.get(protection);
    }
}
