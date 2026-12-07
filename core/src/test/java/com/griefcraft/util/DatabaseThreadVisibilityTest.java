package com.griefcraft.util;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.Assert.assertTrue;

/**
 * The fields the flush loop shares with the rest of the server.
 * <p/>
 * {@link DatabaseThread} writes {@code running} and {@code lastFlush} from the
 * main thread ({@code stop()} and {@code flush()}) and reads them in its own
 * loop. Without {@code volatile} the loop is not required to ever observe the
 * new value, so {@code stop()} could leave a thread that keeps flushing until
 * the JVM exits; {@code lastFlush} is a {@code long} as well, which is not
 * guaranteed to be written atomically on a 32-bit JVM.
 * <p/>
 * The check is on the declaration, because the defect is the missing keyword
 * and there is no behaviour to observe without a running server.
 */
public class DatabaseThreadVisibilityTest {

    private static int modifiersOf(String name) throws Exception {
        Field field = DatabaseThread.class.getDeclaredField(name);

        return field.getModifiers();
    }

    @Test
    public void runningIsVolatile() throws Exception {
        assertTrue("running must be volatile: stop() runs on the main thread",
                Modifier.isVolatile(modifiersOf("running")));
    }

    @Test
    public void lastFlushIsVolatile() throws Exception {
        assertTrue("lastFlush must be volatile: flush() runs on other threads",
                Modifier.isVolatile(modifiersOf("lastFlush")));
    }
}
