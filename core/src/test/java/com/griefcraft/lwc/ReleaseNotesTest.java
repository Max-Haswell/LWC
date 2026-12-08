package com.griefcraft.lwc;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * What the generated release body contains.
 * <p/>
 * Two things were reported against the release page: every release ended with
 * the same build-SHA footer, which tells a reader nothing (GitHub already links
 * the release to its commit), and the change table did not say which commit made
 * a change. The workflow drops the footer and the notes generator adds a
 * clickable commit per row instead.
 */
public class ReleaseNotesTest {

    @Test
    public void theWorkflowDoesNotPrintTheBuildSha() {
        String workflow = read(".github/workflows/release.yml");

        assertFalse("the release body ends with the build SHA again - the release page "
                        + "already ties the release to its commit",
                workflow.contains("echo \"*" + "\u0421\u0431\u043e\u0440\u043a\u0430"));

        assertTrue(workflow.contains("tools/release-notes.sh \"$version\""));
    }

    @Test
    public void theBodyHasNoHeadingsButKeepsTheInstallSteps() {
        // the page renders its own title and lists the jar under "Assets"
        // directly below the text, so the two markdown headings that used to
        // wrap the body were repeating the page. The installation steps
        // themselves are the useful part and must stay - dropping them left a
        // release page with a table and no word about what to do with the jar.
        String workflow = source(".github/workflows/release.yml");

        assertFalse("the release body carries a markdown heading again", workflow.contains("## "));
        assertFalse("the change-table heading is back", workflow.contains("Внесённые изменения"));
        assertFalse("the installation heading is back", workflow.contains("## Установка"));

        assertTrue("the change table still has to be generated",
                workflow.contains("tools/release-notes.sh \"$version\""));

        // the escaped backticks of the generated markdown, as the shell sees them
        String plugins = "\\`plugins/\\`";

        // the steps, in order, still in the generated body
        assertTrue("the release body no longer says how to install the jar: " + workflow,
                workflow.contains("Положите файл в папку " + plugins));
        assertTrue(workflow.contains("Скачайте " + plugins.replace("plugins/", "LWC-v${version}.jar")));
        assertTrue(workflow.contains("Перезапустите сервер."));

        // a heading would be one of the steps losing its "1." prefix
        assertTrue(workflow.contains("1. Скачайте"));
        assertTrue(workflow.contains("2. Положите"));
        assertTrue(workflow.contains("3. Перезапустите"));

        // the block has to look like a block: a bold label on its own line, then
        // the numbered list. A plain list of three lines under the table reads
        // as if it belonged to the change table's last row
        assertTrue("the installation list has no bold label of its own: " + workflow,
                workflow.contains("echo \"**Установка**\""));
        assertTrue("the label has to be its own line, separated from the table",
                workflow.contains("echo \"**Установка**\"") &&
                        workflow.indexOf("**Установка**") < workflow.indexOf("1. Скачайте"));
    }

    @Test
    public void theNotesCarryAClickableCommitColumn() {
        String script = read("tools/release-notes.sh");

        assertTrue("the change table has no commit column: " + script,
                script.contains("| # | Тип | Описание изменения | Коммит |"));
        assertTrue("the commit link has to point at the repository",
                script.contains("/commit/"));
        assertTrue(script.contains("github.com"));
    }

    @Test
    public void theCommitIsTheOneThatAddedTheChangelogSection() {
        String script = read("tools/release-notes.sh");

        assertTrue("the commit is found by searching the history of changelog.md for "
                        + "the release section", script.contains("\"git\", \"log\""));
        assertTrue(script.contains("changelog.md"));
        // git prints newest first; the section was first added by the oldest hit
        assertTrue(script.contains("hashes[-1]"));
    }

    @Test
    public void theWorkflowChecksOutTheWholeHistory() {
        // actions/checkout clones a single commit by default, and the notes
        // generator resolves the commit of a section with "git log -S ... --
        // changelog.md". With one commit in the clone that search can only
        // answer with the commit being built, so every row of the change table
        // pointed at the release itself - and at a different SHA on any rebuild.
        String workflow = read(".github/workflows/release.yml");

        int checkout = workflow.indexOf("uses: actions/checkout@v4");
        assertTrue(checkout >= 0);

        String step = workflow.substring(checkout, Math.min(workflow.length(), checkout + 200));

        assertTrue("the release workflow must fetch the full history "
                        + "(fetch-depth: 0), or the notes link to the wrong commit: " + step,
                step.contains("fetch-depth: 0"));
        assertFalse("a shallow checkout makes the changelog commit unresolvable: " + step,
                step.contains("fetch-depth: 1"));
    }

    @Test
    public void theNotesDegradeWhenGitIsUnavailable() {
        // a release built from a tarball (no .git) must still produce the table,
        // just without the commit column
        String script = read("tools/release-notes.sh");

        assertTrue("without the commit there has to be a three-column fallback: " + script,
                script.contains("| # | Тип | Описание изменения |"));
        assertTrue(script.contains("if commit:"));
    }

    /**
     * The source of a file, comments included.
     * <p/>
     * {@link #read(String)} is used for the shell script, where a line starting
     * with "#" is a command; the workflow needs its comments left in, because
     * the comment above the notes step names the headings that were removed.
     *
     * @param name path relative to the repository root
     * @return the file contents
     */
    private static String source(String name) {
        java.io.File file = new java.io.File(findRoot(), name.replace('/', java.io.File.separatorChar));

        if (!file.isFile()) {
            throw new IllegalStateException(name + " was not found");
        }

        try {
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
        } catch (Exception e) {
            throw new IllegalStateException(name + " could not be read", e);
        }
    }

    private static String read(String name) {
        java.io.File root = findRoot();
        java.io.File file = new java.io.File(root, name.replace('/', java.io.File.separatorChar));

        if (!file.isFile()) {
            throw new IllegalStateException(name + " was not found");
        }

        try {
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
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static java.io.File findRoot() {
        String[] prefixes = {"", ".." + java.io.File.separator,
                ".." + java.io.File.separator + ".." + java.io.File.separator};

        for (String prefix : prefixes) {
            java.io.File file = new java.io.File(prefix + "tools" + java.io.File.separator + "release-notes.sh");

            if (file.isFile()) {
                return file.getAbsoluteFile().getParentFile().getParentFile();
            }
        }

        throw new IllegalStateException("release-notes.sh was not found");
    }
}
