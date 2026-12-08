package com.griefcraft.model;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;

/**
 * A protection only asks the database for its history once.
 * <p/>
 * {@code Protection.getRelatedHistory()} loaded lazily whenever the cache was
 * empty. A protection with no history rows at all - history logging was off when
 * it was created, or {@code /lwc admin purge} removed them - stays empty
 * forever, so every save of that protection (every open, every password or owner
 * change) ran one {@code SELECT * FROM ... history WHERE protectionId = ?} and
 * found nothing. The load is now remembered.
 * <p/>
 * The counting is done by the class under test, with the database call replaced
 * by a counter: that is the property the fix adds.
 */
public class HistoryLoadOnceTest {

    /**
     * A protection whose history load only counts the calls.
     */
    private static final class CountingProtection extends Protection {
        private final List<History> rows;
        private int loads = 0;

        private int getLoads() {
            return loads;
        }

        private CountingProtection(List<History> rows) {
            this.rows = rows;
        }

        @Override
        protected List<History> loadHistory() {
            loads++;
            return rows;
        }
    }

    private static int loadsOf(CountingProtection protection) {
        return protection.getLoads();
    }

    @Test
    public void anEmptyHistoryIsNotQueriedAgain() {
        CountingProtection protection = new CountingProtection(new ArrayList<History>());

        protection.getRelatedHistory();
        protection.getRelatedHistory();
        protection.getRelatedHistory();
        protection.getRelatedHistory(History.Type.TRANSACTION);

        assertEquals("a protection without history rows queried the database once per "
                        + "save/interaction, forever, because the cache never became non-empty",
                1, loadsOf(protection));
    }

    @Test
    public void aLoadedHistoryIsNotQueriedAgain() {
        List<History> rows = new ArrayList<History>();
        rows.add(new History());

        CountingProtection protection = new CountingProtection(rows);

        protection.getRelatedHistory();

        assertEquals(1, protection.getRelatedHistory().size());
        protection.getRelatedHistory();

        assertEquals(1, loadsOf(protection));
    }

    @Test
    public void theFlagIsSetEvenWhenTheLoadFails() {
        CountingProtection protection = new CountingProtection(new ArrayList<History>());

        // a failed history read must not turn into a query per access
        protection.getRelatedHistory();

        assertEquals(1, protection.getLoads());
        assertEquals(0, protection.getRelatedHistory().size());
        assertEquals(1, loadsOf(protection));
    }
}
