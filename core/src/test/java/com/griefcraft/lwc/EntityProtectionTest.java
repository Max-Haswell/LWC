package com.griefcraft.lwc;

import com.griefcraft.model.Protection;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The parts of entity protections that do not need a running server: how a
 * protection knows it covers an entity, and that a missing entity must not make
 * it look corrupted.
 */
public class EntityProtectionTest {

    @Test
    public void blockProtectionHasNoEntity() {
        Protection protection = new Protection();
        protection.setBlockId(54);

        assertNull(protection.getEntity());
        assertFalse(protection.isEntityProtection());
    }

    @Test
    public void entityProtectionIsRecognised() {
        Protection protection = new Protection();
        protection.setEntity("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d");

        assertTrue(protection.isEntityProtection());
        assertEquals("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d", protection.getEntity());
    }

    @Test
    public void blankEntityIsNotAProtection() {
        Protection protection = new Protection();
        protection.setEntity("   ");

        assertFalse(protection.isEntityProtection());
    }

    @Test
    public void entityProtectionIsNeverTreatedAsCorruptedBlock() {
        // isBlockInWorld() is what makes callers delete a protection; for an
        // entity there is no block to compare, and blockId is 0
        Protection protection = new Protection();
        protection.setBlockId(0);
        protection.setEntity("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d");

        assertTrue(protection.isBlockInWorld());
    }

    @Test
    public void entityCanBeClearedWhenAnEntityBecomesABlock() {
        Protection protection = new Protection();
        protection.setEntity("0f2b3c4d-5e6f-7a8b-9c0d-1e2f3a4b5c6d");
        protection.setEntity(null);

        assertFalse(protection.isEntityProtection());
    }
}
