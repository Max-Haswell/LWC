package com.griefcraft.lwc;

import org.bukkit.inventory.ItemStack;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Filling the 54-slot array of {@code LWC.mergeInventories()}.
 * <p/>
 * The loop wrote into the array with an unchecked index, so the 55th item threw
 * ArrayIndexOutOfBoundsException - and the catch block around it called
 * mergeInventories() again with the same arguments, i.e. the same exception
 * forever: a StackOverflowError instead of a result. A full double chest (54
 * slots) plus any other container reaches it, which is the ordinary double
 * chest next to a hopper.
 * <p/>
 * The bounds work now lives in the package-private {@code copyStacks()}, so it
 * can be checked without a server.
 */
public class MergeInventoriesTest {

    private static ItemStack item(int id) {
        return new ItemStack(id);
    }

    private static ItemStack[] items(int count) {
        ItemStack[] contents = new ItemStack[count];

        for (int index = 0; index < count; index++) {
            contents[index] = item(index + 1);
        }

        return contents;
    }

    @Test
    public void contentsAreCopiedFromTheStart() {
        ItemStack[] target = new ItemStack[54];
        int next = LWC.copyStacks(target, items(27), 0);

        assertEquals(27, next);
        assertEquals(1, target[0].getTypeId());
        assertEquals(27, target[26].getTypeId());
        assertNull(target[27]);
    }

    @Test
    public void aFullDoubleChestFillsTheArray() {
        ItemStack[] target = new ItemStack[54];
        int next = LWC.copyStacks(target, items(54), 0);

        assertEquals(54, next);
        assertEquals(54, target[53].getTypeId());
    }

    @Test
    public void moreThanTheArrayIsTruncated() {
        // used to recurse until the stack overflowed
        ItemStack[] target = new ItemStack[54];
        int next = LWC.copyStacks(target, items(54), 0);

        assertEquals(54, next);

        // the second container has nowhere to go and must not touch the array
        next = LWC.copyStacks(target, items(27), next);

        assertEquals(54, next);
        assertEquals(54, target[53].getTypeId());
    }

    @Test
    public void copyingContinuesWhereTheLastOneStopped() {
        ItemStack[] target = new ItemStack[54];
        int next = LWC.copyStacks(target, items(10), 0);
        next = LWC.copyStacks(target, items(5), next);

        assertEquals(15, next);
        assertEquals(10, target[9].getTypeId());
        assertEquals(5, target[14].getTypeId());
        assertNull(target[15]);
    }

    @Test
    public void emptyAndMissingContentsAreIgnored() {
        ItemStack[] target = new ItemStack[54];

        assertEquals(7, LWC.copyStacks(target, null, 7));
        assertEquals(7, LWC.copyStacks(target, new ItemStack[0], 7));
        assertEquals(7, LWC.copyStacks(null, items(3), 7));
    }
}
