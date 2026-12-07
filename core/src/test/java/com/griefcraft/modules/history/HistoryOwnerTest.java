package com.griefcraft.modules.history;

import com.griefcraft.model.History;
import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Who may read a history row.
 * <p/>
 * {@code /lwc details <id>} and the history tool check that the row belongs to
 * the player. The {@code player} column holds the same key as the protection
 * rows - a UUID for everything written since the UUID switch, because
 * {@code LWCPlayer.createHistoryObject()} and {@code PhysDB.registerProtection()}
 * both store {@code UUIDRegistry.toStorageKey(...)} - but the check compared it
 * against {@code player.getName()}. On a current build that answered "no" for
 * every player, so nobody but an admin could read their own history.
 * <p/>
 * The check itself is pure string work, so it is exercised here without a
 * server, a database or a real Player.
 */
public class HistoryOwnerTest {

    private static final UUID UUID_NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    @Test
    public void aUuidRowBelongsToItsPlayer() {
        // this is what the plugin writes today, and what used to be refused
        assertTrue(HistoryModule.isHistoryOwner(UUID_NOTCH.toString(), "Notch", UUID_NOTCH));
    }

    @Test
    public void anUndashedUuidRowBelongsToItsPlayer() {
        assertTrue(HistoryModule.isHistoryOwner("069a79f444e94726a5befca90e38aaf5", "Notch", UUID_NOTCH));
    }

    @Test
    public void aNameRowStillBelongsToItsPlayer() {
        // rows written by builds before the UUID switch
        assertTrue(HistoryModule.isHistoryOwner("Notch", "Notch", UUID_NOTCH));
        assertTrue(HistoryModule.isHistoryOwner("notch", "Notch", UUID_NOTCH));
    }

    @Test
    public void anotherPlayersRowIsRefused() {
        assertFalse(HistoryModule.isHistoryOwner("069a79f4-44e9-4726-a5be-fca90e38aaf5", "Herobrine", UUID.randomUUID()));
        assertFalse(HistoryModule.isHistoryOwner("Herobrine", "Notch", UUID_NOTCH));
    }

    @Test
    public void aRowWithoutAPlayerBelongsToNobody() {
        assertFalse(HistoryModule.isHistoryOwner((String) null, "Notch", UUID_NOTCH));
    }

    @Test
    public void aHistoryObjectIsCheckedThroughItsOwnPlayerColumn() {
        History history = new History();

        // an unsaved object has no player column yet, so nobody claims it
        assertFalse(HistoryModule.isHistoryOwner(history, "Notch", UUID_NOTCH));

        history.setPlayer(UUID_NOTCH.toString());
        assertTrue(HistoryModule.isHistoryOwner(history, "Notch", UUID_NOTCH));
    }
}
