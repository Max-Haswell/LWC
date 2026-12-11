package com.griefcraft.modules.history;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * The page number stored in the "history" action.
 * <p/>
 * The page is free-form text on the action: LWC writes it, but an action can
 * also survive from an older build, come from another plugin, or be edited by
 * hand. The tool handler parsed it with {@code Integer.parseInt()} and then
 * checked only the upper bound, with a comment claiming the negative case had
 * already been handled. It had not:
 * <ul>
 * <li>{@code Integer.parseInt("-3")} answers -3, so the history list was
 * indexed with a negative position and the lookup threw
 * IndexOutOfBoundsException out of the click handler;</li>
 * <li>a value that is not a number (and a missing data) threw
 * NumberFormatException out of the same handler.</li>
 * </ul>
 * Both are checked here without a server, because the parsing is a pure
 * function of the action data.
 */
public class HistoryPageDataTest {

    @Test
    public void aNormalPageIsKeptAsItIs() {
        assertEquals(0, HistoryModule.parsePage("0"));
        assertEquals(3, HistoryModule.parsePage("3"));
        assertEquals(42, HistoryModule.parsePage("42"));
    }

    @Test
    public void surroundingWhitespaceIsIgnored() {
        // the data can be written by another plugin; a stray space is not a
        // reason to fall back to the first page
        assertEquals(7, HistoryModule.parsePage(" 7 "));
    }

    @Test
    public void aNegativePageFallsBackToTheFirstPage() {
        // this used to index the list with -3
        assertEquals(0, HistoryModule.parsePage("-3"));
        assertEquals(0, HistoryModule.parsePage("-1"));
        assertEquals(0, HistoryModule.parsePage(Integer.toString(Integer.MIN_VALUE)));
    }

    @Test
    public void missingOrUnreadableDataFallsBackToTheFirstPage() {
        assertEquals(0, HistoryModule.parsePage(null));
        assertEquals(0, HistoryModule.parsePage(""));
        assertEquals(0, HistoryModule.parsePage("second"));
        assertEquals(0, HistoryModule.parsePage("1.5"));
        assertEquals(0, HistoryModule.parsePage("99999999999999"));
    }

    @Test
    public void thePageIsComparedAsANumberNotAsText() {
        // "10" > "9" as a number but not as text; the sort order of the pages
        // depends on the number
        assertEquals(10, HistoryModule.parsePage("10"));
        assertEquals(9, HistoryModule.parsePage("9"));
    }
}
