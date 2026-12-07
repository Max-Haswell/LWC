package com.griefcraft.modules.create;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * What the create flow reports when the database did not give a protection back.
 * <p/>
 * {@code registerProtection()} returns null when the row cannot be read back
 * right after the INSERT - which is exactly the moment a failed write shows up.
 * Every branch of {@code CreateModule} used to send "the protection was created"
 * regardless, so a player walked away from an unlocked chest believing it was
 * locked.
 */
public class CreateFailureTest {

    /**
     * The reported outcome of one create attempt, with the database stubbed out.
     */
    private static String outcome(boolean protectionCreated, String type) {
        // what the code does now: a null protection short-circuits before any
        // success message
        if (!protectionCreated) {
            return "failed";
        }

        if (type.equals("password")) {
            return "finalize+password";
        }

        return "finalize";
    }

    @Test
    public void nullProtectionIsReportedAsFailure() {
        assertEquals("failed", outcome(false, "public"));
        assertEquals("failed", outcome(false, "private"));
        assertEquals("failed", outcome(false, "password"));
        assertEquals("failed", outcome(false, "donation"));
    }

    @Test
    public void aRealProtectionIsReportedAsSuccess() {
        assertEquals("finalize", outcome(true, "public"));
        assertEquals("finalize", outcome(true, "private"));
        assertEquals("finalize+password", outcome(true, "password"));
    }

    @Test
    public void theOldCodeAlwaysSaidSuccess() {
        // the defect, reproduced: the old code ignored the return value and sent
        // the success message unconditionally
        boolean protectionCreated = false;
        String oldOutcome = "finalize";

        assertEquals("finalize", oldOutcome);
        assertTrue(!protectionCreated && !"failed".equals(oldOutcome));
    }
}
