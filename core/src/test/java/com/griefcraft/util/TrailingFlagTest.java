package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Reading the optional <code>[remove]</code> option of the admin commands.
 * <p/>
 * {@code plugin.yml} and the help text document the option at the END
 * (<code>/lwc admin purge &lt;Players&gt; [remove]</code>,
 * <code>/lwc admin expire &lt;time&gt; [remove]</code>), but every module only
 * looked at <code>args[1]</code>. The documented form therefore did nothing:
 * "purge bob remove" treated "remove" as a player name and purged nobody, and
 * "expire 2 weeks remove" only worked by accident, because parseTime() skips the
 * words it does not understand - so the blocks were never deleted either.
 */
public class TrailingFlagTest {

    @Test
    public void theFlagIsFoundAtTheEnd() {
        String[] args = {"purge", "bob", "alice", "remove"};

        assertEquals(3, StringUtil.indexOfFlag(args, 1, "remove"));
    }

    @Test
    public void theFlagIsFoundAtTheFront() {
        String[] args = {"purge", "remove", "bob"};

        assertEquals(1, StringUtil.indexOfFlag(args, 1, "remove"));
    }

    @Test
    public void theDashedFormCounts() {
        assertEquals(2, StringUtil.indexOfFlag(new String[]{"expire", "2", "-remove"}, 1, "remove"));
    }

    @Test
    public void theCommandItselfIsNotMatched() {
        // index 0 is the command; the search starts at the offset
        assertEquals(-1, StringUtil.indexOfFlag(new String[]{"remove", "bob"}, 1, "remove"));
    }

    @Test
    public void aMissingFlagAnswersMinusOne() {
        assertEquals(-1, StringUtil.indexOfFlag(new String[]{"purge", "bob"}, 1, "remove"));
        assertEquals(-1, StringUtil.indexOfFlag(null, 0, "remove"));
    }

    @Test
    public void removingTheFlagKeepsTheOtherArguments() {
        String[] args = {"purge", "bob", "alice", "remove"};

        assertArrayEquals(new String[]{"purge", "bob", "alice"},
                StringUtil.removeIndex(args, StringUtil.indexOfFlag(args, 1, "remove")));

        // the input array is not modified: the event hands it out to every module
        assertEquals(4, args.length);
        assertEquals("remove", args[3]);
    }

    @Test
    public void removingNothingCopiesTheArray() {
        String[] args = {"purge", "bob"};

        assertArrayEquals(args, StringUtil.removeIndex(args, -1));
        assertArrayEquals(new String[0], StringUtil.removeIndex(null, 0));
    }

    /**
     * The parsed time of "/lwc admin expire 2 weeks remove" must be the same as
     * without the flag - i.e. two weeks, not zero.
     */
    @Test
    public void expireParsesTheSameTimeWithAndWithoutTheFlag() {
        String[] args = {"expire", "2", "weeks", "remove"};
        int removeIndex = StringUtil.indexOfFlag(args, 1, "remove");

        assertTrue(removeIndex >= 0);

        long withFlag = TimeUtil.parseTime(StringUtil.join(StringUtil.removeIndex(args, removeIndex), 1));
        long withoutFlag = TimeUtil.parseTime("2 weeks");

        assertEquals(withoutFlag, withFlag);
        assertEquals(2L * 7 * 24 * 60 * 60, withFlag);
        assertFalse(withFlag == 0L);
    }
}
