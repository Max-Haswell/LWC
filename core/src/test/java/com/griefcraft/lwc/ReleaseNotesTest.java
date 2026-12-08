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
    public void theSectionTitlesAreThirdLevel() {
        // GitHub underlines level-1 and level-2 headings with a rule of its own,
        // so "## Установка" drew a line right above the numbered list and the
        // change title drew one between itself and the table. Level 3 has the
        // same size and weight and no underline, and the page keeps exactly one
        // rule - the one between the halves.
        String workflow = source(".github/workflows/release.yml");

        assertTrue("the change title is gone: " + workflow,
                workflow.contains("echo \"### Внесённые изменения\""));
        assertTrue("the install title is gone: " + workflow,
                workflow.contains("echo \"### Установка\""));

        // no level-1/2 title anywhere in the emitted body
        for (String line : workflow.split("\n")) {
            String trimmed = line.trim();

            if (!trimmed.startsWith("echo ")) {
                continue;
            }
            if (trimmed.startsWith("echo \"## ") || trimmed.startsWith("echo \"# ")) {
                throw new AssertionError("a level-1/2 heading brings its underline back: " + trimmed);
            }
        }

        assertFalse("an underlined (setext) title does the same", workflow.contains("echo \"===\""));

        int changes = workflow.indexOf("### Внесённые изменения");
        int table = workflow.indexOf("tools/release-notes.sh \"$version\"");
        int install = workflow.indexOf("### Установка");
        int steps = workflow.indexOf("1. Скачайте");

        assertTrue("the change title has to stand above the table", changes < table);
        assertTrue("the install title has to stand above the steps", table < install);
        assertTrue(install < steps);
    }

    @Test
    public void aRuleSeparatesTheTableFromTheInstallation() {
        // GitHub draws no line of its own between a table and the next title:
        // without an explicit rule the install title sat directly under the
        // table and read as its last row
        String workflow = source(".github/workflows/release.yml");
        String[] lines = workflow.split("\n");

        int table = -1;
        int rule = -1;

        for (int i = 0; i < lines.length; i++) {
            if (lines[i].contains("tools/release-notes.sh \"$version\"")) {
                table = i;
            } else if (table >= 0 && rule < 0 && lines[i].contains("echo \"---\"")) {
                // after the table: the comments above the step mention it too
                rule = i;
            }
        }

        assertTrue("the release body has no horizontal rule after the table: " + workflow, rule > table);

        int install = -1;
        for (int i = rule; i < lines.length; i++) {
            if (lines[i].contains("echo \"### Установка\"")) {
                install = i;
            }
        }

        assertTrue("the rule belongs above the install title", rule < install);

        // markdown only treats it as a rule when it stands alone, so the line
        // before it and the line after it have to emit an empty line
        assertTrue("the rule needs a blank line above it: " + lines[rule - 1].trim(),
                lines[rule - 1].trim().equals("echo"));
        assertTrue("the rule needs a blank line below it: " + lines[rule + 1].trim(),
                lines[rule + 1].trim().equals("echo"));
    }

    @Test
    public void theInstallStepsAreTheFourOnTheReleasePage() {
        // the four lines the release page shows, in this order. Downloading the
        // jar, dropping it into plugins/, removing the build that is already
        // there - the step people skip, and then wonder why the server still
        // runs the old version - and a restart.
        String workflow = source(".github/workflows/release.yml");

        String[] steps = {
                "1. Скачайте \\`LWC-v${version}.jar\\`.",
                "2. Положите файл в папку \\`plugins/\\` вашего сервера.",
                "3. Удалите предыдущую версию LWC если она имеется.",
                "4. Перезапустите сервер.",
        };

        int previous = 0;
        for (String step : steps) {
            int at = workflow.indexOf(step);

            assertTrue("the install block lost a step: " + step + " in " + workflow, at > 0);
            assertTrue("the steps are out of order at: " + step, at > previous);
            previous = at;
        }

        // a fifth step is a change of the layout, not a wording fix
        assertFalse("the install list grew past the four lines of the page",
                workflow.contains("5. "));
    }

    @Test
    public void theChangeTableHasNoTypeColumn() {
        // three columns squeezed the description - the only column a reader is
        // after - into a few words per line, and the category ("Исправлено",
        // "Добавлено") only repeated the wording of the item itself
        String script = read("tools/release-notes.sh");
        String header = headerLine(script);

        assertTrue("the table lost its description column: " + header,
                header.equals("| # | Описание изменения | Коммит |"));
        assertFalse("a category column is in the header again: " + header, header.contains("| Тип |"));

        // and the rows have to match the header, or the table renders as text
        assertTrue(script.contains("\"| %d | %s | %s |\" % (index, clean(item), link)"));
        assertTrue("the fallback table has to drop the commit column, not the description",
                script.contains("rows = [\"| # | Описание изменения |\","));
    }

    /**
     * The header row of a markdown table in the notes generator.
     *
     * @param script the script source
     * @return the header line, trimmed
     */
    private static String headerLine(String script) {
        for (String line : script.split("\n")) {
            int start = line.indexOf("\"| # |");

            if (start >= 0) {
                int end = line.indexOf("\"", start + 1);

                return line.substring(start + 1, end >= 0 ? end : line.length());
            }
        }

        throw new IllegalStateException("the script has no table header");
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
