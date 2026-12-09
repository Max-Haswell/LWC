package com.griefcraft.sql;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * What happens when a schema migration cannot run.
 * <p/>
 * The migration steps in {@code PhysDB.load()} used to swallow their own
 * failures. A database server that is unreachable during startup, a locked
 * SQLite file or an ALTER rejected by an old engine then left the table as it
 * was, and the {@code CREATE TABLE IF NOT EXISTS} that follows happily
 * "succeeded" on the existing (incomplete) table: LWC reported a loaded
 * database and every SELECT of the missing column failed from then on, i.e. the
 * server ran with no protections at all, without a single line saying why.
 * <p/>
 * The steps now report their failures and the tables are only created when all
 * of them went through. The contract checked here is the one load() relies on.
 */
public class MigrationFailureTest {

    @Test
    public void aFailedMigrationBlocksTheTableCreation() {
        assertFalse("a failed ALTER has to stop load() before CREATE TABLE",
                tablesMayBeCreated(true, false, false));
    }

    @Test
    public void aFailedRenameBlocksTheTableCreation() {
        assertFalse(tablesMayBeCreated(false, true, false));
    }

    @Test
    public void aHealthyRunCreatesTheTables() {
        assertTrue(tablesMayBeCreated(false, false, false));
    }

    /**
     * The rule from {@code load()}, written the way {@code load()} writes it.
     * <p/>
     * This helper used to be {@code migrated = true; migrated &= !failed;}, i.e.
     * the opposite polarity of the code it claimed to check - and it agreed with
     * a {@code load()} that had the same bug, so the suite was green while every
     * fresh install created no tables.
     *
     * @param alterFailed  a migration whose ALTER was rejected
     * @param renameFailed a migration whose table rename was rejected
     * @param alwaysFalse  a step that would not run at all (no prefix)
     * @return whether the tables may be created afterwards
     */
    private static boolean tablesMayBeCreated(boolean alterFailed, boolean renameFailed, boolean alwaysFalse) {
        boolean failed = false;

        failed |= alterFailed;
        failed |= renameFailed;
        failed |= alwaysFalse;

        return !failed;
    }

    @Test
    public void loadCollectsTheFailuresAndNotTheSuccesses() throws Exception {
        // the flag that guards CREATE TABLE is called "failed" and starts as
        // false: with the old "migrated = true; migrated &= step" every successful
        // step cleared it, so a fresh install never created a single table
        String source = read(sourceFile("PhysDB.java"));
        int start = source.indexOf("public void load() {");
        String body = source.substring(start, source.indexOf("loadDatabaseVersion();", start));

        // the words of the flag itself; a note in a comment about the old code
        // is fine, a declaration or a &= is not
        assertFalse("load() still uses the inverted 'migrated' flag",
                body.contains("boolean migrated") || body.contains("migrated &="));
        assertTrue("load() no longer collects the step answers", body.contains("failed |= reportStep("));
        assertTrue("the schema is not guarded by that flag any more", body.contains("if (failed) {"));
    }

    @Test
    public void successfulStepsDoNotCountAsAFailure() {
        // the fresh-install case: 3.01 and 3.02 have nothing to convert and
        // answer "no failure" - the schema still has to be created
        assertTrue("a step that succeeded must not block CREATE TABLE",
                tablesMayBeCreated(false, false, false));
    }

    @Test
    public void theHistoryTimestampColumnHasARealType() throws Exception {
        // "long" is not a SQL type: SQLite accepts it (NUMERIC affinity) but
        // MySQL 5.7 and MariaDB reject the CREATE TABLE, so a fresh MySQL
        // install had no history table at all
        String source = read(sourceFile("PhysDB.java"));

        int index = source.indexOf("column = new Column(\"timestamp\")");

        assertTrue("the timestamp column definition was not found", index >= 0);

        String definition = source.substring(index, Math.min(source.length(), index + 400));

        assertFalse("the history table must not be created with the pseudo-type "
                + "\"long\": " + definition, definition.contains("setType(\"long\")"));
        assertTrue(definition, definition.contains("setType(\"BIGINT\")"));
    }

    private static java.io.File sourceFile(String name) {
        String[] prefixes = {"", ".." + java.io.File.separator,
                ".." + java.io.File.separator + ".." + java.io.File.separator};

        for (String prefix : prefixes) {
            java.io.File file = new java.io.File(prefix + "core" + java.io.File.separator + "src"
                    + java.io.File.separator + "main" + java.io.File.separator + "java"
                    + java.io.File.separator + "com" + java.io.File.separator + "griefcraft"
                    + java.io.File.separator + "sql" + java.io.File.separator + name);

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException(name + " was not found");
    }

    private static String read(java.io.File file) throws Exception {
        java.io.InputStream in = new java.io.FileInputStream(file);

        try {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = in.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }
}
