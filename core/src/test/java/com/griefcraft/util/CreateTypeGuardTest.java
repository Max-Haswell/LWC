package com.griefcraft.util;

import com.griefcraft.model.Protection;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

/**
 * {@link Protection.Type#matchType(String)} is the bridge between a free text
 * protection type and the enum, and it throws {@link IllegalArgumentException}
 * for anything it does not know.
 * <p/>
 * Both call sites have to treat that as "not a valid type": the command handler
 * (<code>/lwc -c &lt;type&gt;</code>) has always caught it, while the handler for
 * the click that creates the protection (<code>onBlockInteract</code>) did not.
 * The action it reads is a plain object that is written by one method and read
 * by another - it can carry anything, e.g. when a plugin put it there or the
 * data outlived a reload - and the exception then escaped out of the click, with
 * the "create" mode still armed, so the player saw an internal error on every
 * click and had no way to leave the mode.
 */
public class CreateTypeGuardTest {

    @Test
    public void aKnownTypeIsMatched() {
        assertEquals(Protection.Type.PUBLIC, Protection.Type.matchType("public"));
        assertEquals(Protection.Type.PASSWORD, Protection.Type.matchType("PASSWORD"));
        assertEquals(Protection.Type.DONATION, Protection.Type.matchType("donation"));
    }

    @Test
    public void anUnknownTypeThrows() {
        String[] invalid = {"", " ", "private2", "public2", "a.*"};

        for (String type : invalid) {
            try {
                Protection.Type.matchType(type);
                fail("matchType(\"" + type + "\") answered a type instead of throwing");
            } catch (IllegalArgumentException expected) {
                // the exception both call sites have to handle
                assertNotNull(expected.getMessage());
            }
        }
    }

    @Test
    public void theReservedTypesAreMatchedButCreateNothing() {
        // RESERVED1/2 keep the ordinal order of the enum and have no toString()
        // of their own, so "/lwc -c reserved1" does pass matchType. The create
        // handler has no branch for them, which is why the registration falls
        // through to "the block could not be locked" instead of writing a row
        // of a type nothing can read.
        assertEquals(Protection.Type.RESERVED1, Protection.Type.matchType("reserved1"));
        assertEquals(Protection.Type.RESERVED2, Protection.Type.matchType("reserved2"));
    }
}
