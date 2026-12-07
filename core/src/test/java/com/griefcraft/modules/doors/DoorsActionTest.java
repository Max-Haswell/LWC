package com.griefcraft.modules.doors;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * The door action read from doors.yml.
 * <p/>
 * An admin may trim the file, and a file written by an older LWC has no
 * {@code doors.action} at all. That used to reach
 * {@code strAction.equalsIgnoreCase(...)} in {@code load()} as a null, i.e. the
 * plugin threw while loading an optional module and refused to start.
 */
public class DoorsActionTest {

    @Test
    public void missingActionFallsBackToToggling() {
        assertEquals(DoorsModule.Action.TOGGLE, DoorsModule.resolveAction(null));
    }

    @Test
    public void openAndCloseIsRecognisedRegardlessOfCase() {
        assertEquals(DoorsModule.Action.OPEN_AND_CLOSE, DoorsModule.resolveAction("openAndClose"));
        assertEquals(DoorsModule.Action.OPEN_AND_CLOSE, DoorsModule.resolveAction("openandclose"));
    }

    @Test
    public void anythingElseToggles() {
        assertEquals(DoorsModule.Action.TOGGLE, DoorsModule.resolveAction("toggle"));
        assertEquals(DoorsModule.Action.TOGGLE, DoorsModule.resolveAction(""));
        assertEquals(DoorsModule.Action.TOGGLE, DoorsModule.resolveAction("nonsense"));
    }
}
