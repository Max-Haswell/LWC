package com.griefcraft.lwc;

import org.bukkit.inventory.ItemStack;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * What {@code LWC.depositItems()} answers when it could not store anything.
 * <p/>
 * The method only does work when the block's state is an
 * {@code InventoryHolder}, and then fell through to an empty map - which every
 * caller reads as "the whole stack went in". {@code DropTransferModule} removes
 * the dropped item right after that call, so dropping an item while
 * <code>/lwc droptransfer</code> pointed at a block that is no longer a chest
 * (replaced by a door, a block from a removed mod) deleted the stack; the same
 * happened for a furnace whose two slots were taken.
 * <p/>
 * The answer itself is the package-private {@code unstoredItems()}, so it can
 * be checked without a server.
 */
public class DepositItemsTest {

    @Test
    public void aStackThatCouldNotBeStoredIsReportedBack() {
        ItemStack stack = new ItemStack(1, 5);
        Map<Integer, ItemStack> remaining = LWC.unstoredItems(stack);

        assertEquals("the caller has to give the stack back", 1, remaining.size());
        assertTrue(remaining.containsValue(stack));
        assertEquals(5, remaining.values().iterator().next().getAmount());
    }

    @Test
    public void theWholeStackIsReportedNotASlot() {
        // the map is keyed by inventory slot; 0 stands for "the whole stack"
        ItemStack stack = new ItemStack(264, 32);
        Map<Integer, ItemStack> remaining = LWC.unstoredItems(stack);

        assertEquals(Integer.valueOf(0), remaining.keySet().iterator().next());
        assertEquals(32, remaining.get(0).getAmount());
    }
}
