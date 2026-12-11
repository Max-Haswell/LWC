package com.griefcraft.model;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Flags of a protection.
 * <p/>
 * {@link Protection#addFlag(Flag)} refuses a null; {@link
 * Protection#removeFlag(Flag)} dereferenced it. The caller is
 * {@code /lwc flag <name> off} through {@code BaseFlagModule}, which always
 * builds a Flag - but the pair is part of the public API, and a module that
 * hands in null used to get a {@code NullPointerException} thrown out of the
 * command handler after the event had already been cancelled.
 * <p/>
 * Removing a flag the protection does not have is also not a change: it used to
 * set {@code modified = true}, which queued a database write for nothing.
 */
public class ProtectionFlagsTest {

    private static Protection protection() {
        // nothing in the flag bookkeeping needs a server or a database
        Protection protection = new Protection();
        protection.setId(1);

        return protection;
    }

    @Test
    public void removingANullFlagIsIgnored() {
        Protection protection = protection();

        // used to throw NullPointerException
        protection.removeFlag(null);

        assertFalse(protection.hasFlag(Flag.Type.MAGNET));
    }

    @Test
    public void removingAFlagThatIsThere() {
        Protection protection = protection();

        assertTrue(protection.addFlag(new Flag(Flag.Type.MAGNET)));
        assertTrue(protection.hasFlag(Flag.Type.MAGNET));

        protection.removeFlag(new Flag(Flag.Type.MAGNET));
        assertFalse(protection.hasFlag(Flag.Type.MAGNET));
    }

    @Test
    public void removingAFlagThatIsNotThereChangesNothing() {
        Protection protection = protection();
        protection.addFlag(new Flag(Flag.Type.MAGNET));

        // removing one that is not there must leave the other in place
        protection.removeFlag(new Flag(Flag.Type.REDSTONE));

        assertTrue(protection.hasFlag(Flag.Type.MAGNET));
        assertFalse(protection.hasFlag(Flag.Type.REDSTONE));
    }
}
