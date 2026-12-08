package com.griefcraft.lwc;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.junit.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Filling the second half of a double chest.
 * <p/>
 * <code>/lwc droptransfer</code> and the magnet flag hand a whole stack to
 * <code>LWC.depositItems()</code>, and the caller deletes the dropped item as
 * soon as the answer is empty - an empty answer means "everything was stored".
 * So a leftover that is not reported back is a destroyed stack.
 * <p/>
 * Two things used to go wrong here, both of them silent: only the first entry of
 * <code>addItem()</code>'s answer was offered to the other half (a nearly full
 * first half next to a stack bigger than one slot answers several entries), and
 * the answer of the second half then replaced the list instead of being merged
 * into it.
 */
public class DoubleChestDepositTest {

    @Test
    public void everyLeftoverIsOfferedToTheOtherHalf() {
        Map<Integer, ItemStack> leftInFirstHalf = new LinkedHashMap<Integer, ItemStack>();
        leftInFirstHalf.put(0, new ItemStack(264, 32));
        leftInFirstHalf.put(1, new ItemStack(264, 16));

        RecordingInventory otherHalf = new RecordingInventory();

        LWC.depositIntoOtherHalf(containerBlock(otherHalf), leftInFirstHalf);

        assertEquals("both leftover stacks must reach the other half", 2, otherHalf.offered.size());
        assertEquals(32, otherHalf.offered.get(0).getAmount());
        assertEquals(16, otherHalf.offered.get(1).getAmount());
    }

    @Test
    public void whatTheOtherHalfCannotTakeIsReportedBack() {
        Map<Integer, ItemStack> leftInFirstHalf = new HashMap<Integer, ItemStack>();
        leftInFirstHalf.put(0, new ItemStack(264, 32));

        // a full other half takes nothing and answers the stack it was given
        RecordingInventory otherHalf = new RecordingInventory();
        otherHalf.refuseEverything = true;

        Map<Integer, ItemStack> remaining = LWC.depositIntoOtherHalf(containerBlock(otherHalf), leftInFirstHalf);

        assertEquals("an empty answer here means the stack was stored", 1, remaining.size());
        assertEquals(32, remaining.values().iterator().next().getAmount());
    }

    @Test
    public void nothingToDepositMeansNothingHappens() {
        RecordingInventory otherHalf = new RecordingInventory();
        Map<Integer, ItemStack> empty = new HashMap<Integer, ItemStack>();

        assertSame(empty, LWC.depositIntoOtherHalf(containerBlock(otherHalf), empty));
        assertTrue("the other half must not be touched for an empty answer", otherHalf.offered.isEmpty());
    }

    @Test
    public void aHalfThatIsNoLongerAContainerKeepsEverything() {
        Map<Integer, ItemStack> leftInFirstHalf = new HashMap<Integer, ItemStack>();
        leftInFirstHalf.put(0, new ItemStack(264, 32));

        // half of the double chest was replaced by a door or a modded block
        Block notAContainer = proxy(Block.class, new InvocationHandler() {
            public Object invoke(Object proxy, Method method, Object[] args) {
                if ("getState".equals(method.getName())) {
                    return null;
                }

                throw new UnsupportedOperationException(method.getName());
            }
        });

        Map<Integer, ItemStack> remaining = LWC.depositIntoOtherHalf(notAContainer, leftInFirstHalf);

        assertSame("losing the map here deletes the stack", leftInFirstHalf, remaining);
    }

    /**
     * An inventory that records what it was offered and, optionally, keeps
     * nothing.
     */
    private static class RecordingInventory {
        final List<ItemStack> offered = new ArrayList<ItemStack>();
        boolean refuseEverything;

        Map<Integer, ItemStack> addItem(ItemStack... stacks) {
            Map<Integer, ItemStack> remaining = new LinkedHashMap<Integer, ItemStack>();
            int slot = 0;

            for (ItemStack stack : stacks) {
                offered.add(stack);

                if (refuseEverything) {
                    remaining.put(slot, stack);
                }

                slot++;
            }

            return remaining;
        }
    }

    /**
     * A block whose state is an InventoryHolder handing out the given inventory.
     */
    private static Block containerBlock(final RecordingInventory inventory) {
        final Inventory bukkitInventory = proxy(Inventory.class, new InvocationHandler() {
            public Object invoke(Object proxy, Method method, Object[] args) {
                if ("addItem".equals(method.getName())) {
                    return inventory.addItem((ItemStack[]) args[0]);
                }

                throw new UnsupportedOperationException(method.getName());
            }
        });

        final InventoryHolder holder = proxy(InventoryHolder.class, new InvocationHandler() {
            public Object invoke(Object proxy, Method method, Object[] args) {
                if ("getInventory".equals(method.getName())) {
                    return bukkitInventory;
                }

                throw new UnsupportedOperationException(method.getName());
            }
        });

        final BlockState state = proxy(BlockState.class, new InvocationHandler() {
            public Object invoke(Object proxy, Method method, Object[] args) {
                if ("getType".equals(method.getName())) {
                    return Material.CHEST;
                }

                throw new UnsupportedOperationException(method.getName());
            }
        });

        // the holder interface has to be visible on the state: depositIntoOtherHalf
        // asks for "state instanceof InventoryHolder"
        return proxy(Block.class, new InvocationHandler() {
            public Object invoke(Object proxy, Method method, Object[] args) {
                if ("getState".equals(method.getName())) {
                    return holderState(state, holder);
                }

                throw new UnsupportedOperationException(method.getName());
            }
        });
    }

    /**
     * A BlockState that also answers as the given InventoryHolder.
     */
    private static Object holderState(final BlockState state, final InventoryHolder holder) {
        return Proxy.newProxyInstance(DoubleChestDepositTest.class.getClassLoader(),
                new Class[]{BlockState.class, InventoryHolder.class}, new InvocationHandler() {
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if ("getInventory".equals(method.getName())) {
                            return holder.getInventory();
                        }

                        if ("getType".equals(method.getName())) {
                            return state.getType();
                        }

                        throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return (T) Proxy.newProxyInstance(DoubleChestDepositTest.class.getClassLoader(),
                new Class[]{type}, handler);
    }
}
