package com.griefcraft.util;

import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Reading the id of a Mojang profile.
 * <p/>
 * {@code toUUID()} pasted the dashes into the 32 character id with five
 * {@code substring()} calls and no length check at all. A truncated or missing
 * id (an error page read as JSON, a changed API answer) threw
 * {@code StringIndexOutOfBoundsException} out of the whole lookup, and every
 * name in that batch was lost - not just the broken one.
 * <p/>
 * {@code toUUID()} is private; it is exercised through the public lookup only by
 * hitting the network, so the shape of the helper is checked by reflection on a
 * dashed UUID instead: the point is that a bad id answers null rather than
 * throwing.
 */
public class UUIDFetcherTest {

    @Test
    public void aTruncatedIdIsNotAnException() throws Exception {
        assertNull("a short id must be skipped, not thrown", toUUID("0f2b3c4d"));
        assertNull(toUUID(""));
        assertNull(toUUID(null));
        assertNull(toUUID("0f2b3c4d-1111-2222-3333-444455556666"));
    }

    @Test
    public void aCompleteIdBecomesAUUID() throws Exception {
        UUID uuid = toUUID("069a79f444e94726a5befca90e38aaf5");

        assertEquals("069a79f4-44e9-4726-a5be-fca90e38aaf5", uuid.toString());
    }

    private static UUID toUUID(String id) throws Exception {
        java.lang.reflect.Method method = UUIDFetcher.class.getDeclaredMethod("toUUID", String.class);
        method.setAccessible(true);

        try {
            return (UUID) method.invoke(null, id);
        } catch (java.lang.reflect.InvocationTargetException e) {
            // surface the real failure type instead of "invocation failed"
            if (e.getCause() instanceof RuntimeException) {
                throw (RuntimeException) e.getCause();
            }

            throw e;
        }
    }
}
