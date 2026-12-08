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
    public void theBodyIsSplitByTwoHeadings() {
        // the release page is two halves - what changed and how to install it -
        // and GitHub draws a rule above every "##" heading, which is what
        // separates them. Without the headings the table and the numbered list
        // ran together as one block of text.
        String workflow = source(".github/workflows/release.yml");

        assertTrue("the change half has no heading: " + workflow,
                workflow.contains("echo \"## Внесённые изменения\""));
        assertTrue("the install half has no heading: " + workflow,
                workflow.contains("echo \"## Установка\""));

        // a heading belongs above its own half, not below it
        int changes = workflow.indexOf("## Внесённые изменения");
        int table = workflow.indexOf("tools/release-notes.sh \"$version\"");
        int install = workflow.indexOf("## Установка");
        int steps = workflow.indexOf("1. Скачайте");

        assertTrue("the change heading has to stand above the table", changes < table);
        assertTrue("the install heading has to stand above the steps", table < install);
        assertTrue(install < steps);
    }

    @Test
    public void theInstallStepsAreAllThere() {
        String workflow = source(".github/workflows/release.yml");

        // the escaped backticks of the generated markdown, as the shell sees them
        String plugins = "\\`plugins/\\`";

        assertTrue("the release body no longer says where the jar goes: " + workflow,
                workflow.contains("Положите файл в папку " + plugins));
        assertTrue(workflow.contains("Скачайте " + plugins.replace("plugins/", "LWC-v${version}.jar")));
        assertTrue(workflow.contains("Перезапустите сервер."));

        // numbered, or GitHub renders them as one paragraph of prose
        assertTrue(workflow.contains("1. Скачайте"));
        assertTrue(workflow.contains("2. Положите"));
        assertTrue(workflow.contains("3. Перезапустите"));
    }

    @Test
    public void theChangeTableHasNoTypeColumn() {
        // three columns squeezed the description - the only column a reader is
        // after - into a few words per line, and the category ("Исправлено",
        // "Добавлено") only repeated the wording of the item itself
        String script = read("tools/release-notes.sh");

        assertTrue("the table lost its description column: " + script,
                script.contains("| # | Описание изменения | Коммит |"));
        assertFalse("the type column is back in the table header", script.contains("| Тип |"));

        // and the rows have to match the header, or the table renders as text
        assertTrue(script.contains("\"| %d | %s | %s |\" % (index, clean(item), link)"));
    }

    @Test
    public void theNotesCarryAClickableCommitColumn() {
        String script = read("tools/release-notes.sh");

        assertTrue("the change table has no commit column: " + script,
                script.contains("| # | Описание изменения | Коммит |"));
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

        assertTrue("without the commit there has to be a two-column fallback: " + script,
                script.contains("| # | Описание изменения |"));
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
