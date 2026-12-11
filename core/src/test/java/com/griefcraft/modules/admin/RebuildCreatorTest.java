package com.griefcraft.modules.admin;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The "creator" metadata of a history row, as used by
 * <code>/lwc admin rebuild</code>.
 * <p/>
 * The rebuild turns an active history row back into a protection and uses the
 * row's creator as the owner. {@code History#getString()} answers an empty
 * string for a row that does not carry the key - it never answers null - so the
 * {@code creator == null} test the rebuild shipped with could never fire. A row
 * without a creator was then registered as a PRIVATE protection owned by "",
 * which locks the block for everybody, including the player who built it.
 */
public class RebuildCreatorTest {

    @Test
    public void aRealCreatorIsUsable() {
        assertTrue(AdminRebuild.hasUsableCreator("Notch"));
        assertTrue(AdminRebuild.hasUsableCreator("069a79f4-44e9-4726-a5be-fca90e38aaf5"));
    }

    @Test
    public void theEmptyStringIsNotACreator() {
        // this is what getString() answers for a history row without the key,
        // i.e. the case the old null check was meant to catch and did not
        assertFalse(AdminRebuild.hasUsableCreator(""));
        assertFalse(AdminRebuild.hasUsableCreator("   "));
    }

    @Test
    public void nullIsNotACreator() {
        assertFalse(AdminRebuild.hasUsableCreator(null));
    }
}
