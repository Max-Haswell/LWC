package com.griefcraft.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The modes of a player, keyed by name.
 * <p/>
 * They used to live in a {@code HashSet<Mode>}, and {@link Mode} has neither
 * {@code equals()} nor {@code hashCode()}: every {@code enableMode()} added
 * another entry with the same name and {@code disableMode()} removed only one of
 * them. In practice {@code /cdroptransfer on} after a chest was selected pushed a
 * second "+dropTransfer", so {@code /cdroptransfer off} left the player
 * transferring items into the chest (and the "dropTransfer" mode holding the
 * target id could still point at the older chest).
 * <p/>
 * The class only touches the player when it is asked for its name or UUID, so
 * the mode bookkeeping can be exercised without a server.
 */
public class LWCPlayerModesTest {

    private static LWCPlayer player() {
        // no Bukkit involvement in the paths under test
        return new LWCPlayer(null, null);
    }

    private static Mode mode(String name) {
        Mode mode = new Mode();
        mode.setName(name);

        return mode;
    }

    @Test
    public void enablingTheSameModeTwiceKeepsOne() {
        LWCPlayer player = player();

        player.enableMode(mode("+dropTransfer"));
        player.enableMode(mode("+dropTransfer"));

        assertEquals(1, player.getModes().size());
        assertTrue(player.hasMode("+dropTransfer"));
    }

    @Test
    public void disablingRemovesTheModeEntirely() {
        LWCPlayer player = player();

        player.enableMode(mode("+dropTransfer"));
        player.enableMode(mode("+dropTransfer"));

        // the caller passes a *different* instance of the same mode, which is
        // what DropTransferModule does: it builds a new Mode on /cdroptransfer off
        assertTrue(player.disableMode(mode("+dropTransfer")));
        assertFalse(player.hasMode("+dropTransfer"));
        assertEquals(0, player.getModes().size());
    }

    @Test
    public void reEnablingReplacesTheStoredInstance() {
        LWCPlayer player = player();

        Mode first = mode("dropTransfer");
        first.setData("12");
        player.enableMode(first);

        Mode second = mode("dropTransfer");
        second.setData("34");
        player.enableMode(second);

        Mode stored = player.getMode("dropTransfer");

        assertNotNull(stored);
        // the target chest has to be the one selected last
        assertEquals("34", stored.getData());
    }

    @Test
    public void unknownModeIsNull() {
        LWCPlayer player = player();

        assertNull(player.getMode("nope"));
        assertFalse(player.hasMode("nope"));
        assertFalse(player.disableMode(mode("nope")));
    }

    @Test
    public void unnamedModeIsIgnored() {
        LWCPlayer player = player();
        Mode nameless = new Mode();

        // no name means there is nothing to key it by: ignoring it must not
        // throw, and must not add an entry that can never be removed
        assertFalse(player.enableMode(nameless));
        assertFalse(player.enableMode(null));
        assertFalse(player.disableMode(null));
        assertEquals(0, player.getModes().size());
    }
}
