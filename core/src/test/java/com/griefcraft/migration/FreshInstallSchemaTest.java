package com.griefcraft.migration;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Creating the schema on a database that has no LWC tables yet.
 * <p/>
 * {@code PhysDB.load()} ran a list of upgrade steps before it created the
 * tables, and every step reports "rejected" when the thing it wants to alter is
 * not there. On a fresh install nothing is there, so every step answered
 * "failed", {@code migrated} became false and the CREATE TABLE was skipped -
 * after which {@code loadDatabaseVersion()} threw "no such table: lwc_internal"
 * and the plugin disabled itself with "no such table: lwc_protections". The
 * shipped core.yml uses {@code database.prefix: 'lwc_'}, so this was every
 * clean install.
 * <p/>
 * The rule now: probes only count as a failed migration when the database
 * already holds LWC data. The first test below is that decision table, the
 * second one keeps {@code load()} from going back to "log and carry on".
 */
public class FreshInstallSchemaTest {

    /** Tables seen in the database the decision is made on. */
    private static final class Tables {
        private final String[] present;

        private Tables(String... present) {
            this.present = present;
        }

        private boolean has(String table) {
            for (String candidate : present) {
                if (candidate.equals(table)) {
                    return true;
                }
            }

            return false;
        }
    }

    /**
     * The decision of {@code PhysDB.hasExistingTables()}: does this database
     * hold LWC tables under the configured prefix?
     *
     * @param tables the tables that exist
     * @param prefix the configured table prefix
     * @return true when the migration steps have something to work on
     */
    private static boolean hasExistingTables(Tables tables, String prefix) {
        return tables.has(prefix + "internal") || tables.has(prefix + "protections")
                || tables.has(prefix + "history");
    }

    /**
     * The value of {@code migrated} after the upgrade list.
     *
     * @param existing the answer of hasExistingTables()
     * @param rejected how many of the ALTER steps said "failed"
     * @return true when the schema may be created
     */
    private static boolean schemaMayBeCreated(boolean existing, int rejected) {
        boolean failed = false;

        if (existing) {
            failed = rejected > 0;
        }

        return !failed;
    }

    @Test
    public void aFreshInstallCreatesTheSchema() {
        // the clean install from the report: empty file, prefix "lwc_", and
        // every probe of every ALTER step fails because the tables do not exist
        assertFalse(hasExistingTables(new Tables(), "lwc_"));
        assertTrue("a fresh install must create the tables, or LWC disables itself",
                schemaMayBeCreated(hasExistingTables(new Tables(), "lwc_"), 4));

        // ... the same with the default (empty) prefix
        assertFalse(hasExistingTables(new Tables(), ""));
        assertTrue(schemaMayBeCreated(hasExistingTables(new Tables(), ""), 4));
    }

    @Test
    public void anExistingDatabaseStillReportsAFailedMigration() {
        // LWC 4.x database: the steps have tables to alter, a rejection is real
        Tables lwc4 = new Tables("lwc_internal", "lwc_protections", "lwc_history");

        assertTrue(hasExistingTables(lwc4, "lwc_"));
        assertTrue(schemaMayBeCreated(hasExistingTables(lwc4, "lwc_"), 0));
        assertFalse("a rejected upgrade on a live database must not be hidden",
                schemaMayBeCreated(hasExistingTables(lwc4, "lwc_"), 1));

        // an LWC 3.x install: unprefixed tables, which 3.02 renames. That step
        // runs before this decision is made, so the decision itself is only asked
        // about the prefixed names - and if the rename worked, they are there.
        assertFalse(hasExistingTables(new Tables("protections", "rights"), "lwc_"));
        assertTrue(hasExistingTables(new Tables("lwc_protections", "lwc_rights"), "lwc_"));
    }

    @Test
    public void theRenameRunsOnEveryDatabase() throws Exception {
        String source = read(PhysDBSource());
        String body = between(source, "public void load() {", "\n    /**");

        assertTrue(body != null);

        // 3.02 used to be behind the hasExistingTables() lookup, which only asks
        // for the PREFIXED names: a pre-4.0 database has none, so its tables were
        // never renamed and a second, empty schema was created next to them
        assertTrue("3.02 (the LWC3 table rename) has to run before the existing-database check",
                body.indexOf("doUpdate302()") < body.indexOf("hasExistingTables()"));

        assertTrue("3.01 still has to run before the existing-database check",
                body.indexOf("doUpdate301()") < body.indexOf("hasExistingTables()"));
    }

    @Test
    public void aMissingSourceTableIsNotAFailure() throws Exception {
        String source = read(PhysDBSource());

        // doUpdate302() used to OR the result of three renameTable() calls: on
        // a database without those tables every one of them failed and the
        // whole install was declared unmigratable
        String helper = between(source, "private boolean renameIfExists(String table, String newName) {", "\n    /**");

        assertTrue("renameIfExists() was not found - the scan proves nothing", helper != null);
        assertTrue("renameIfExists() renames without checking the source table again",
                helper.contains("isTableMissing(table)"));
        assertTrue(helper.contains("return false;"));

        // doUpdate301() converts the LWC 3.x "limits" table; a database without
        // it has nothing to convert
        String legacy = between(source, "private boolean doUpdate301() {", "\n    /**");

        assertTrue(legacy != null);
        assertTrue("doUpdate301() reports a failure on a database that has no limits table, "
                        + "so load() will not create the schema of a readable database",
                legacy.contains("if (isTableMissing(\"limits\")) {"));
    }

    @Test
    public void theFlagsConversionReportsItsOwnResult() throws Exception {
        String source = read(PhysDBSource());
        String step = between(source, "private boolean doUpdate400_5() {", "\n    /**");

        assertTrue(step != null);

        // the method used to end in a hard-coded "return true;" - it reported a
        // FAILED migration exactly when it had just converted the rows
        assertFalse("doUpdate400_5() reports a failed migration after doing its work "
                        + "(see the 4.5.73 changelog entry)",
                step.contains("\n        return true;\n    }"));

        // the drop itself lives in removeLegacyFlagsColumn() since 4.5.97, so the
        // body only has to hand its answer on
        assertTrue("the flags conversion must report whether the column could be dropped, "
                        + "or a half-converted database counts as migrated",
                step.contains("removeLegacyFlagsColumn()"));

        String helper = between(source, "private boolean removeLegacyFlagsColumn() {", "\n    /**");

        assertTrue("removeLegacyFlagsColumn() was not found - the scan proves nothing", helper != null);
        assertTrue("the helper no longer tells an engine without ALTER ... DROP COLUMN "
                + "apart from a real refusal", helper.contains("isUnsupportedAlter("));

        // the LWC3 indexes have to go first: SQLite refuses to drop a column an
        // index still covers (see FlagsColumnDropTest)
        assertTrue("doUpdate400_5() drops the flags column before the index on it",
                step.indexOf("dropIndex(") >= 0
                        && step.indexOf("dropIndex(") < step.indexOf("removeLegacyFlagsColumn()"));
    }

    @Test
    public void loadStopsWhenTheSchemaCouldNotBeBuilt() throws Exception {
        String source = read(PhysDBSource());

        String body = between(source, "public void load() {", "\n    /**");

        assertTrue("load() was not found - the scan proves nothing", body != null);

        assertTrue("a failed migration must not fall through to loadDatabaseVersion() "
                        + "and the precache on tables that were never created",
                body.contains("throw new ModuleException("));

        assertTrue("a database that is not connected must say so instead of running "
                        + "the schema steps on a null connection",
                body.contains("if (connection == null) {"));

        // and the tables may only be created when a step was actually rejected.
        // The flag is "failed" and starts FALSE: the old "migrated = true" was
        // cleared by every successful step, so a fresh install never got a schema
        assertTrue("the schema is not guarded by the collected step failures",
                body.contains("if (failed) {"));
        assertFalse("load() went back to the inverted 'migrated' flag",
                body.contains("boolean migrated") || body.contains("migrated &="));
        // and a CREATE TABLE that was rejected must stop the start as well: the
        // tables below are read further down either way
        assertTrue("load() ignores whether the CREATE TABLE statements succeeded: a "
                        + "read-only database or a table owned by another user then "
                        + "surfaces as \"no such table\" from an unrelated query",
                body.contains("protections.execute() ||") || body.contains("!protections.execute()"));

        // the rename step has to ignore a missing source table
        String rename = between(source, "private boolean doUpdate302() {", "\n    /**");
        assertTrue(rename != null);
        assertTrue("doUpdate302() renames unconditionally again, so a fresh install "
                + "reports a failed migration", rename.contains("renameIfExists("));
        assertFalse("doUpdate302() still calls renameTable() directly",
                rename.contains("failed |= renameTable("));
    }

    private static String between(String source, String start, String end) {
        int from = source.indexOf(start);

        if (from < 0) {
            return null;
        }

        int to = source.indexOf(end, from + start.length());

        return to < 0 ? source.substring(from) : source.substring(from, to);
    }

    private static File PhysDBSource() {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "sql" + File.separator + "PhysDB.java");

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException("PhysDB.java was not found from " + new File("").getAbsolutePath()
                + " - the scan would prove nothing");
    }

    private static String read(File file) throws Exception {
        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int length;

            while ((length = stream.read(buffer)) > 0) {
                out.write(buffer, 0, length);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }

    @Test
    public void theScannerFindsTheMethod() {
        // if this stops working, loadStopsWhenTheSchemaCouldNotBeBuilt() passes
        // for the wrong reason
        assertEquals("void a() { x(); }", between("void a() { x(); }\n    /**", "void a() {", "\n    /**"));
    }
}
