package com.griefcraft.sql;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The 4.0.0_2 step: converting the LWC3 {@code rights} table.
 * <p/>
 * Two things went wrong there. The step answered "failed" without saying so
 * (its signature was void and it swallowed RuntimeException), and the version
 * counter was moved on regardless - so a conversion that never finished was
 * never retried. And it read the rights rows while calling
 * {@code loadProtection()} for every row, which goes through the same cached
 * statements: the driver closes the previous {@code ResultSet} on the next
 * execution, so the second half of the rights table was silently dropped.
 * <p/>
 * This is a source scan: both are structural, and neither shows up in a test
 * that does not have a whole server around it.
 */
public class RightsConversionTest {

    @Test
    public void aRejectedConversionDoesNotAdvanceTheVersion() throws Exception {
        String source = read(sourceFile("PhysDB.java"));
        String body = between(source, "private void performMigrationSteps(LWC lwc) {", "\n    /**");

        assertTrue("performMigrationSteps() was not found", body != null);
        assertTrue("4.0.0_2 no longer reports whether it worked",
                body.contains("if (!doUpdate400_2()) {"));

        // the version may only move when the step answered "no failure": the
        // increment has to be INSIDE that if, not after it
        int failed = body.indexOf("if (!doUpdate400_2()) {");
        int increment = body.indexOf("incrementDatabaseVersion();", failed);
        int closing = body.indexOf("\n        }", failed);

        assertTrue("the version is incremented even when the conversion failed",
                increment > 0 && increment < closing);
    }

    @Test
    public void theConversionDoesNotUseTheCachedStatements() throws Exception {
        String source = read(sourceFile("PhysDB.java"));
        String body = between(source, "private boolean doUpdate400_2() {", "\n    /**");

        assertTrue(body != null);

        assertFalse("doUpdate400_2() loads protections through the shared statement cache while "
                + "it is reading the rights cursor - the driver closes the cursor on the next "
                + "execution of the same statement, so rows are silently lost",
                body.contains("loadProtection("));
        assertTrue("the rights are written with a plain UPDATE on the data column",
                body.contains("UPDATE \" + prefix + \"protections SET data = ?"));
    }

    @Test
    public void theSchemaVersionIsTheLastStep() throws Exception {
        String source = read(sourceFile("PhysDB.java"));
        String body = between(source, "private void performMigrationSteps(LWC lwc) {", "\n    /**");

        assertTrue(body != null);

        // the constant is what startup prints; if a new step is added and the
        // constant is not moved, the log tells the admin a version that is not the
        // one the database is actually being brought to
        int last = body.lastIndexOf("if (databaseVersion == ");
        String step = body.substring(last, body.indexOf(")", last));
        int expected = Integer.parseInt(step.replace("if (databaseVersion == ", "").trim()) + 1;

        assertTrue("SCHEMA_VERSION does not match the last migration step (" + step + ")",
                source.contains("public static final int SCHEMA_VERSION = " + expected + ";"));
    }

    @Test
    public void theMigrationKeepsThePrecacheAwayFromTheSchema() throws Exception {
        String source = read(sourceFile("PhysDB.java"));

        String precache = between(source, "public void precache() {", "\n    /**");

        assertTrue(precache != null);
        assertTrue("precache() has to stay off the schema while the migration runs",
                precache.contains("migrating || !schemaReady"));

        assertTrue("the migration flag is never raised", source.contains("migrating = true;"));
        assertTrue("the migration flag is never lowered", source.contains("migrating = false;"));
    }

    private static String between(String source, String start, String end) {
        int from = source.indexOf(start);

        if (from < 0) {
            return null;
        }

        int to = source.indexOf(end, from + start.length());

        return to < 0 ? source.substring(from) : source.substring(from, to);
    }

    private static File sourceFile(String name) {
        for (String prefix : new String[]{"", ".." + File.separator,
                ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "sql" + File.separator + name);

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException(name + " was not found from " + new File("").getAbsolutePath());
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
}
