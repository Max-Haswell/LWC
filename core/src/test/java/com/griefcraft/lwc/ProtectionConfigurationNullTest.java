package com.griefcraft.lwc;

import com.griefcraft.util.ProtectionConfigurationCache;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * A block that is not protectable has no configuration value - and that answer
 * has to be cacheable.
 * <p/>
 * This is the crash from a live 1.7.10 server (LWC 4.5.65/4.5.66):
 *
 * <pre>
 * java.lang.NullPointerException
 *     at java.util.concurrent.ConcurrentHashMap.putVal
 *     at com.griefcraft.lwc.LWC.resolveProtectionConfiguration
 *     at com.griefcraft.lwc.LWC.isProtectable
 *     at com.griefcraft.listeners.LWCPlayerListener.onPlayerInteract
 * </pre>
 *
 * The shipped core.yml defines only {@code protections.blocks.<name>.enabled},
 * never {@code protections.enabled}, so {@code isProtectable()} resolves to null
 * for grass, dirt, stone and every other block that is not protected. The cache
 * used to be a HashMap, which stores null happily; turning it into a
 * ConcurrentHashMap (for the async cleanup task) made every single right-click on
 * an unprotected block and every opened container throw out of the event handler.
 */
public class ProtectionConfigurationNullTest {

    @Test
    public void aMissingKeyIsRememberedInsteadOfThrowing() {
        ProtectionConfigurationCache cache = new ProtectionConfigurationCache();

        assertNull("a block with no configuration entry resolves to null",
                cache.resolve("2-2-enabled", new ProtectionConfigurationCache.Lookup() {
                    public String lookup() {
                        return null;
                    }
                }));

        assertTrue("the \"not configured\" answer has to be memoised, otherwise every "
                + "right-click on an unprotected block re-reads the whole config", cache.has("2-2-enabled"));
        assertEquals(1, cache.size());
    }

    @Test
    public void aRememberedMissingKeyAnswersNull() {
        ProtectionConfigurationCache cache = new ProtectionConfigurationCache();

        cache.resolve("2-2-enabled", new ProtectionConfigurationCache.Lookup() {
            public String lookup() {
                return null;
            }
        });

        // this is the second click on the same grass block
        assertNull(cache.resolve("2-2-enabled", ProtectionConfigurationCache.NONE));
    }

    @Test
    public void aConfiguredKeyIsReturnedAsIs() {
        ProtectionConfigurationCache cache = new ProtectionConfigurationCache();

        assertEquals("true", cache.resolve("54-0-enabled", new ProtectionConfigurationCache.Lookup() {
            public String lookup() {
                return "true";
            }
        }));

        // the memoised value is used, the lookup must not run again
        assertEquals("true", cache.resolve("54-0-enabled", ProtectionConfigurationCache.NONE));
    }

    @Test
    public void anEmptyStringIsNotTheSameAsMissing() {
        // "" is a value the admin can write (autoRegister:) and it means
        // something different from "no key at all", so it must survive the round
        // trip through the cache
        ProtectionConfigurationCache cache = new ProtectionConfigurationCache();

        assertEquals("", cache.resolve("k", new ProtectionConfigurationCache.Lookup() {
            public String lookup() {
                return "";
            }
        }));
        assertEquals("", cache.resolve("k", ProtectionConfigurationCache.NONE));
    }

    @Test
    public void concurrentWritersAndReadersDoNotThrow() throws Exception {
        // the admin cleanup resolves configurations from an async task while the
        // main thread resolves them for every click
        final ProtectionConfigurationCache cache = new ProtectionConfigurationCache();
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        final CountDownLatch start = new CountDownLatch(1);

        Thread writer = new Thread(new Runnable() {
            public void run() {
                try {
                    start.await();

                    for (int i = 0; i < 4000; i++) {
                        cache.resolve("2-" + (i % 64) + "-enabled", new ProtectionConfigurationCache.Lookup() {
                            public String lookup() {
                                return null;
                            }
                        });
                    }
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                }
            }
        });

        writer.start();
        start.countDown();

        for (int i = 0; i < 4000; i++) {
            cache.resolve("2-" + (i % 64) + "-enabled", ProtectionConfigurationCache.NONE);
        }

        writer.join(TimeUnit.SECONDS.toMillis(30));

        assertTrue(writer.isAlive() == false);

        if (failure.get() != null) {
            throw new AssertionError("a null value in the cache still throws: " + failure.get());
        }
    }
}
