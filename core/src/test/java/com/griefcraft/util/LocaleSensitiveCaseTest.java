package com.griefcraft.util;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Case folding that is not pinned to {@code Locale.ROOT}.
 * <p/>
 * {@link String#toLowerCase()} and {@link String#toUpperCase()} use the JVM's
 * <b>default</b> locale, which is the server machine's locale. On a Turkish
 * machine ({@code tr_TR}) the dotted/dotless i rules make
 * {@code "ITEM".toLowerCase()} into {@code "ıtem"} rather than {@code "item"},
 * and {@code "on".toUpperCase()} into {@code "ON"} with a dotted İ.
 * <p/>
 * Every string LWC folds here is a protocol value, not natural language: an enum
 * name that becomes a locale key ({@code protection.item.notice.protected}), a
 * permission node ({@code lwc.flag.magnet}), a configuration key
 * ({@code trapped_chest}, {@code protections.blocks.<name>.<node>}), a material
 * name looked up through {@code Material.getMaterial(key.toUpperCase())}, a
 * command type ({@code /lwc -c private}), a world name in
 * {@code protections.disabledWorlds}, a player name key in the UUID caches or a
 * unit in {@code /lwc admin expire 2 weeks}. All of them are spelled in ASCII, so
 * the answer must never depend on the machine the server happens to run on.
 * <p/>
 * The second test is a source scan: the ones that were fixed once must not come
 * back, and a new call site has to be written with an explicit locale as well.
 */
public class LocaleSensitiveCaseTest {

    @Test
    public void turkishRuleOnlyAppliesWhenTheLocaleIsNotPinned() {
        // the mechanism, spelled out - this is what the scan below prevents
        Locale previous = Locale.getDefault();

        try {
            Locale.setDefault(new Locale("tr", "TR"));

            // the defect: the dotted/dotless i rule of the Turkish locale. The
            // two checks below are what the source scan enforces, word for word,
            // so the mechanism this test describes is the one it prevents.
            assertFalse("the Turkish locale has no effect here - the rest of this test proves nothing",
                    "ITEM".toLowerCase().equals("item"));
            assertFalse("the Turkish locale has no effect here - the rest of this test proves nothing",
                    "private".toUpperCase().equals("PRIVATE"));

            // the fix
            assertEquals("item", "ITEM".toLowerCase(Locale.ROOT));
            assertEquals("private", "PRIVATE".toLowerCase(Locale.ROOT));
            assertEquals("PRIVATE", "private".toUpperCase(Locale.ROOT));
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    public void noSourceFoldsCaseWithTheDefaultLocale() throws Exception {
        List<String> offenders = new ArrayList<String>();
        List<File> files = new ArrayList<File>();

        collect(new File("core/src/main/java"), files);
        collect(new File("../core/src/main/java"), files);
        collect(new File("modules"), files);
        collect(new File("../modules"), files);

        assertFalse("the source scan found no sources - the roots it reads are wrong, so the guard proves nothing",
                files.isEmpty());

        for (File file : files) {
            String[] lines = read(file).split("\n");

            for (int i = 0; i < lines.length; i++) {
                String code = stripComment(lines[i]);

                if (code.contains(".toLowerCase()") || code.contains(".toUpperCase()")) {
                    offenders.add(file.getName() + ":" + (i + 1) + " -> " + lines[i].trim());
                }
            }
        }

        assertTrue("these calls fold case with the JVM's default locale (Turkish servers spell \"ITEM\" "
                        + "as \"ıtem\" there). Pass Locale.ROOT:\n" + join(offenders),
                offenders.isEmpty());
    }

    /**
     * Drop a trailing line comment, so the explanation of this rule does not
     * match itself.
     */
    private static String stripComment(String line) {
        int comment = line.indexOf("//");

        return comment < 0 ? line : line.substring(0, comment);
    }

    private static void collect(File dir, List<File> files) {
        File[] children = dir.listFiles();

        if (children == null) {
            return;
        }

        for (File child : children) {
            if (child.isDirectory()) {
                collect(child, files);
            } else if (child.getName().endsWith(".java")) {
                files.add(child);
            }
        }
    }

    private static String read(File file) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        InputStream in = new FileInputStream(file);

        try {
            byte[] buffer = new byte[4096];
            int read;

            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } finally {
            in.close();
        }

        return new String(out.toByteArray(), "UTF-8");
    }

    private static String join(List<String> values) {
        StringBuilder builder = new StringBuilder();

        for (String value : values) {
            builder.append("  ").append(value).append('\n');
        }

        return builder.toString();
    }
}
