package com.griefcraft.util.locale;

import com.griefcraft.scripting.ModuleLoader;
import org.junit.After;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.URL;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * A custom locale lives in <code>plugins/LWC/locale/</code> of whatever data
 * folder the server uses, and is looked up through this class loader.
 * <p/>
 * {@link LocaleClassLoader#findResource(String)} built its URL by
 * concatenation: <code>new URL("file:" + file.getAbsolutePath())</code>. In a
 * URL the characters <code>#</code>, <code>?</code> and <code>%</code> are
 * syntax, so a data folder named e.g. <code>LWC #2</code> (a second server on
 * the same host keeps its plugins folder next to the first) cut the path short
 * at the <code>#</code> and pointed at a file that does not exist. The custom
 * locale was then ignored without a single line in the log: the server kept
 * answering with the bundled messages.
 */
public class LocaleClassLoaderTest {

    private static final String[] TRICKY_NAMES = {
            "LWC #2",       // fragment separator
            "LWC?2",        // query separator
            "LWC 100%",     // percent escape
    };

    @After
    public void restoreRootPath() {
        ModuleLoader.ROOT_PATH = "plugins/LWC/";
    }

    @Test
    public void aDataFolderWithUrlSyntaxStillFindsTheLocale() throws Exception {
        for (String tricky : TRICKY_NAMES) {
            File root = createFolder(tricky);
            ModuleLoader.ROOT_PATH = root.getAbsolutePath() + File.separator;

            File locale = new File(new File(root, "locale"), "lwc_zz.properties");
            write(locale, "lwc.test=Hallo\n");

            URL found = new LocaleClassLoader().getResource("lwc_zz.properties");

            assertNotNull("the custom locale in a data folder named \"" + tricky
                    + "\" was not found, so every customised message is ignored", found);

            assertEquals("the URL does not point at the locale file",
                    locale.getCanonicalFile(), new File(found.toURI()).getCanonicalFile());
        }
    }

    @Test
    public void aMissingLocaleIsACleanMiss() throws Exception {
        File root = createFolder("LWC plain");
        ModuleLoader.ROOT_PATH = root.getAbsolutePath() + File.separator;

        // the folder exists but holds no such locale: building the URL from the
        // path alone answered one anyway, for a file that is not there
        assertNull("a locale that does not exist answered a URL",
                new LocaleClassLoader().getResource("lwc_zz.properties"));
    }

    private static File createFolder(String name) throws Exception {
        File root = new File(System.getProperty("java.io.tmpdir"), "lwc-locale-test-" + name.replaceAll("[^A-Za-z0-9]", "_"));

        deleteRecursively(root);
        new File(root, "locale").mkdirs();

        return root;
    }

    private static void write(File file, String contents) throws Exception {
        Writer writer = new OutputStreamWriter(new FileOutputStream(file), "UTF-8");

        try {
            writer.write(contents);
        } finally {
            writer.close();
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }

        File[] children = file.listFiles();

        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }

        file.delete();
    }

}
