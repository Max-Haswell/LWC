package com.griefcraft.modules.history;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * The currency placeholder of {@code /lwc history}.
 * <p/>
 * {@code LWC#getCurrency()} answers null while the plugin is loading (the field
 * is assigned in {@code load()}) and after a disable, and both history lines
 * called {@code getMoneyName()} on it: one missing currency turned the whole
 * history entry into a NullPointerException.
 */
public class HistoryMoneyNameTest {

    @Test
    public void aMissingPluginInstanceHasNoCurrencyName() {
        assertEquals("", HistoryModule.moneyName(null));
    }
}
