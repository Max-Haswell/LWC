package com.griefcraft.lwc;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The two messages of {@code /lwc mode persist} say the opposite of what the
 * command does, in Russian.
 * <p/>
 * {@code PersistModule} sends {@code protection.modes.persist.finalize} when the
 * mode is switched <b>on</b> and {@code protection.modes.persist.off} when it is
 * switched <b>off</b>. The English text follows that ("Your commands will now
 * persist" / "... will no longer persist"). The Russian pair was swapped: turning
 * the mode on answered "Ваши команды не будут сохраняться" (your commands will not
 * be saved), and turning it off answered "Режим сохранения команд выключен" -
 * which is what the player was told when they enabled it. A player who read the
 * answer switched the mode back and forth to get the opposite of what they asked
 * for.
 * <p/>
 * The check is on the words of the two values: the "on" message has to say the
 * commands <b>will</b> be saved, and the "off" message has to say they will
 * <b>no longer</b> be.
 */
public class PersistModeLocaleTest {

    @Test
    public void theRussianPairIsNotSwapped() throws Exception {
        Map<String, String> ru = locale("ru");

        String on = ru.get("protection.modes.persist.finalize");
        String off = ru.get("protection.modes.persist.off");

        assertTrue("protection.modes.persist.finalize is missing from the Russian locale", on != null);
        assertTrue("protection.modes.persist.off is missing from the Russian locale", off != null);

        assertFalse("turning the mode ON tells the player their commands will NOT be saved, which is "
                        + "what the OFF message is for: " + on,
                on.contains("не будут сохраняться"));

        assertTrue("turning the mode ON no longer says that the commands will be saved: " + on,
                on.contains("сохраняться"));

        assertTrue("turning the mode OFF no longer says that the commands will not be saved: " + off,
                off.contains("не будут сохраняться"));
    }

    @Test
    public void theEnglishPairIsTheReference() throws Exception {
        Map<String, String> en = locale("en");

        assertTrue("the English ON message changed shape - the Russian pair is checked against it",
                en.get("protection.modes.persist.finalize").contains("will now persist"));
        assertTrue("the English OFF message changed shape - the Russian pair is checked against it",
                en.get("protection.modes.persist.off").contains("no longer persist"));
    }

    @Test
    public void theRussianOnMessageNamesACommandThatExists() throws Exception {
        String on = locale("ru").get("protection.modes.persist.finalize");

        // "/lwc" alone with no argument is not a way out of the mode;
        // "/lwc remove modes" is what FreeModule implements
        assertFalse("the ON message tells the player to type bare /lwc to leave the mode: " + on,
                on.contains("/lwc, что бы убрать режим"));

        assertTrue("the ON message no longer names /lwc remove modes (the command that disables every "
                        + "mode): " + on,
                on.contains("/lwc remove modes"));
    }

    /**
     * The values of one locale, with the trailing backslash continuation of the
     * properties format already joined.
     */
    private static Map<String, String> locale(String language) throws Exception {
        Map<String, String> entries = new LinkedHashMap<String, String>();
        String pendingKey = null;
        StringBuilder pendingValue = null;

        String text = read("core/src/main/resources/lang/lwc_" + language + ".properties")
                .replace("\r\n", "\n");

        for (String line : text.split("\n")) {
            if (pendingKey != null) {
                pendingValue.append(line);

                if (pendingValue.toString().endsWith("\\")) {
                    pendingValue.setLength(pendingValue.length() - 1);
                    continue;
                }

                entries.put(pendingKey, pendingValue.toString());
                pendingKey = null;
                continue;
            }

            String trimmed = line.trim();

            if (trimmed.isEmpty() || trimmed.startsWith("#") || line.indexOf('=') < 0) {
                continue;
            }

            String key = line.substring(0, line.indexOf('=')).trim();
            String value = line.substring(line.indexOf('=') + 1);

            if (value.endsWith("\\") && !value.endsWith("\\\\")) {
                pendingKey = key;
                pendingValue = new StringBuilder(value.substring(0, value.length() - 1));
            } else {
                entries.put(key, value);
            }
        }

        if (pendingKey != null) {
            entries.put(pendingKey, pendingValue.toString());
        }

        assertFalse("no entries were read from the " + language + " locale", entries.isEmpty());

        return entries;
    }

    private static String read(String path) throws Exception {
        File file = file(path);

        FileInputStream stream = new FileInputStream(file);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;

            while ((read = stream.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }

            return new String(out.toByteArray(), "UTF-8");
        } finally {
            stream.close();
        }
    }

    private static File file(String path) {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + path);

            if (file.isFile()) {
                return file;
            }
        }

        throw new IllegalStateException(path + " was not found from "
                + new File("").getAbsolutePath());
    }
}
