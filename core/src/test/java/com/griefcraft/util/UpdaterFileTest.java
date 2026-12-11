package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * {@link UpdaterFile} is a value object: two of them name the same file.
 * <p/>
 * The class overrode {@code equals()} and not {@code hashCode()}, and its
 * {@code equals()} read the two locations from the <em>other</em> object and
 * called {@code equals()} on those instead of comparing them null-safely. Both
 * constructors take whatever the updater list carried, so a null location is a
 * normal state for this class, not a broken one.
 */
public class UpdaterFileTest {

    @Test
    public void equalFilesAnswerTheSameHash() {
        UpdaterFile first = new UpdaterFile("plugins/update/", "http://example.org/LWC.jar");
        UpdaterFile second = new UpdaterFile("plugins/update/", "http://example.org/LWC.jar");

        assertTrue("two files with the same locations are not equal", first.equals(second));
        assertTrue("equals() is not symmetric", second.equals(first));

        // a HashSet is what the update list is kept in: with no hashCode() the
        // same file is offered (and downloaded) twice
        assertEquals("equal objects answered different hashes, so a HashSet holds both",
                first.hashCode(), second.hashCode());
    }

    @Test
    public void aDifferentLocationIsADifferentFile() {
        UpdaterFile first = new UpdaterFile("plugins/update/", "http://example.org/LWC.jar");
        UpdaterFile second = new UpdaterFile("plugins/other/", "http://example.org/LWC.jar");

        assertFalse(first.equals(second));

        // JUnit 4.10 has no assertNotEquals()
        assertTrue("different objects answered the same hash by accident",
                first.hashCode() != second.hashCode());
    }

    @Test
    public void nullLocationsAreComparedInsteadOfThrowing() {
        // the single-argument constructor copies the value it is given, so a
        // null remote location is exactly what a malformed update entry makes
        UpdaterFile first = new UpdaterFile("plugins/update/", null);
        UpdaterFile second = new UpdaterFile("plugins/update/", null);

        assertTrue("two equal files with a null location are not equal", first.equals(second));
        assertEquals(first.hashCode(), second.hashCode());

        UpdaterFile third = new UpdaterFile("plugins/update/", "http://example.org/LWC.jar");

        assertFalse("a null location equals a real one", first.equals(third));
        assertFalse("equals() is not symmetric with a null location", third.equals(first));
    }

    @Test
    public void aNonNullLocationIsNotEqualToNull() {
        UpdaterFile first = new UpdaterFile("a", "b");

        assertFalse(first.equals(new UpdaterFile("a", null)));
        assertFalse(first.equals(new UpdaterFile(null, "b")));
        assertFalse("something that is not an UpdaterFile was accepted", first.equals("a"));
        assertFalse(first.equals(null));
    }
}
