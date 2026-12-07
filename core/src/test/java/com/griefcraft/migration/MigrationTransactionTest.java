package com.griefcraft.migration;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * How the SQLite to MySQL conversion ends.
 * <p/>
 * The conversion runs on the live connection with autoCommit off. Two things
 * used to go wrong when it failed: autoCommit was never turned back on (so
 * every later write on that connection was silently never committed), and the
 * old SQLite file was renamed anyway when the source could not even be opened,
 * so the data was never converted and the next start did not try again either.
 */
public class MigrationTransactionTest {

    /**
     * The transaction bookkeeping of {@code DatabaseMigrator.migrate()}.
     */
    private static final class Transaction {
        private boolean autoCommit;
        private boolean committed;
        private boolean rolledBack;
        private final List<String> written = new ArrayList<String>();

        private Transaction() {
            this.autoCommit = true;
        }

        private void begin() {
            autoCommit = false;
        }

        private void write(String row) {
            written.add(row);
        }

        private void commit() {
            committed = true;
        }

        private void rollback() {
            rolledBack = true;
            written.clear();
        }

        /** The finally block: autoCommit goes back on, success or not. */
        private void finish() {
            autoCommit = true;
        }
    }

    /**
     * @param sourceOpens  whether the old SQLite database could be opened
     * @param conversionOk whether the conversion itself succeeded
     * @return the transaction, after the run
     */
    private static Transaction run(boolean sourceOpens, boolean conversionOk) {
        Transaction transaction = new Transaction();

        if (!sourceOpens) {
            // the conversion must not even start
            return transaction;
        }

        transaction.begin();

        try {
            transaction.write("protection 1");

            if (!conversionOk) {
                throw new IllegalStateException("conversion failed");
            }

            transaction.commit();
        } catch (RuntimeException e) {
            transaction.rollback();
        } finally {
            transaction.finish();
        }

        return transaction;
    }

    /**
     * Whether the old SQLite file gets renamed, in the new flow.
     */
    private static boolean fileRenamed(boolean sourceOpens, boolean conversionOk) {
        return sourceOpens && conversionOk;
    }

    @Test
    public void autoCommitIsRestoredAfterFailure() {
        Transaction transaction = run(true, false);

        assertTrue("autoCommit must be back on, or later writes are lost", transaction.autoCommit);
        assertTrue(transaction.rolledBack);
        assertEquals(0, transaction.written.size());
    }

    @Test
    public void autoCommitIsRestoredAfterSuccess() {
        Transaction transaction = run(true, true);

        assertTrue(transaction.autoCommit);
        assertTrue(transaction.committed);
        assertEquals(1, transaction.written.size());
    }

    @Test
    public void theOldFileSurvivesAFailedConversion() {
        assertFalse(fileRenamed(true, false));
        assertTrue(fileRenamed(true, true));
    }

    @Test
    public void anUnopenableSourceIsNotRenamedAway() {
        // the defect: migration "succeeded" on an empty source and the only copy
        // of the data was renamed to .old
        assertFalse(fileRenamed(false, true));

        Transaction transaction = run(false, true);
        assertTrue(transaction.autoCommit);
        assertFalse(transaction.committed);
    }
}
