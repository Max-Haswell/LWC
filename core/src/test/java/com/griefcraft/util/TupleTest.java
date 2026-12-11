package com.griefcraft.util;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * {@link Tuple} is the value type of the API helpers, so it has to behave like
 * a value: equal contents must compare equal, the halves may be null, and equal
 * tuples must land in the same hash bucket.
 * <p/>
 * It used to compare its halves with {@code ==} and dereference them in
 * {@code hashCode()}. Two tuples built from equal but distinct values - two
 * {@code String}s, or two {@code Integer}s above the autoboxing cache of 127 -
 * were therefore not equal, so a tuple could not be used as a map key at all,
 * and a tuple holding a null threw {@code NullPointerException} out of an
 * ordinary {@code put()}.
 */
public class TupleTest {

    @Test
    public void equalContentsAreEqual() {
        // two Integer instances above the shared cache range: == is false for
        // them, equals() is true
        Tuple<Integer, String> left = new Tuple<Integer, String>(Integer.valueOf(1000), new String("owner"));
        Tuple<Integer, String> right = new Tuple<Integer, String>(Integer.valueOf(1000), new String("owner"));

        assertTrue(left.equals(right));
        assertTrue(right.equals(left));
        assertEquals(left.hashCode(), right.hashCode());
    }

    @Test
    public void differentContentsAreNotEqual() {
        Tuple<Integer, String> left = new Tuple<Integer, String>(1, "a");
        Tuple<Integer, String> right = new Tuple<Integer, String>(1, "b");

        assertFalse(left.equals(right));
    }

    @Test
    public void anObjectIsEqualToItself() {
        Tuple<String, String> tuple = new Tuple<String, String>("x", "y");

        assertTrue(tuple.equals(tuple));
        assertFalse(tuple.equals(null));
        assertFalse(tuple.equals("not a tuple"));
    }

    @Test
    public void nullHalvesAreAllowed() {
        Tuple<String, String> first = new Tuple<String, String>(null, "y");
        Tuple<String, String> second = new Tuple<String, String>(null, "y");
        Tuple<String, String> third = new Tuple<String, String>("x", null);
        Tuple<String, String> empty = new Tuple<String, String>(null, null);

        // hashCode() used to throw here
        first.hashCode();
        empty.hashCode();

        assertTrue(first.equals(second));
        assertEquals(first.hashCode(), second.hashCode());
        assertFalse(first.equals(third));
        assertFalse(first.equals(empty));
    }

    @Test
    public void usableAsAMapKey() {
        Map<Tuple<String, String>, String> map = new HashMap<Tuple<String, String>, String>();

        map.put(new Tuple<String, String>("world", "owner"), "value");

        assertEquals("value", map.get(new Tuple<String, String>("world", "owner")));
        assertNull(map.get(new Tuple<String, String>("world", "someone else")));
    }
}
