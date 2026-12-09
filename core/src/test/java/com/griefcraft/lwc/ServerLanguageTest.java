package com.griefcraft.lwc;

import com.griefcraft.util.locale.ServerLanguage;
import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The language of LWC's own console lines.
 * <p/>
 * The lines that explain a startup failure or a rejected migration used to be
 * English string constants, so a server running with {@code core.locale: ru} (or
 * with {@code -Dhaswellcore.language=ru}) answered its players in Russian and
 * its admin in English, in the same log file.
 */
public class ServerLanguageTest {

    /**
     * The languages LWC ships a translation for (see core/src/main/resources/lang).
     */
    private static final String[] BUNDLED = {"en", "ru", "cz", "da", "de", "es", "fr", "hu", "it",
            "nl", "pl", "sv"};

    @After
    public void clearProperty() {
        System.clearProperty(ServerLanguage.PROPERTY);
        ServerLanguage.reset();
    }

    @Test
    public void theLaunchFlagIsUsed() {
        System.setProperty(ServerLanguage.PROPERTY, "ru");
        ServerLanguage.reset();

        assertEquals("ru", ServerLanguage.get());
    }

    @Test
    public void theRegionIsDropped() {
        // HaswellCore passes whatever the launcher was started with
        System.setProperty(ServerLanguage.PROPERTY, "ru_RU");
        ServerLanguage.reset();

        assertEquals("ru", ServerLanguage.get());
    }

    @Test
    public void aLanguageWithoutATranslationFallsBackToEnglish() {
        System.setProperty(ServerLanguage.PROPERTY, "xx");
        ServerLanguage.reset();

        assertEquals("en", ServerLanguage.get());
    }

    @Test
    public void withoutTheFlagEnglishIsTheDefault() {
        // the JVM in a test container is not necessarily English, so this only
        // asserts the shape: a bundled language, or "en"
        ServerLanguage.reset();

        String language = ServerLanguage.get();

        assertTrue("unexpected language: " + language, ServerLanguage.isBundled(language));
    }

    @Test
    public void onlyBundledLanguagesAreAccepted() {
        assertTrue(ServerLanguage.isBundled("en"));
        assertTrue(ServerLanguage.isBundled("ru"));
        assertTrue(ServerLanguage.isBundled("de"));

        assertFalse(ServerLanguage.isBundled(null));
        assertFalse(ServerLanguage.isBundled(""));
        assertFalse(ServerLanguage.isBundled("xx"));
    }

    @Test
    public void messagesAreTranslated() {
        System.setProperty(ServerLanguage.PROPERTY, "ru");
        ServerLanguage.reset();

        String message = ServerLanguage.message("startup.failed", "нет базы");

        assertTrue("the Russian message is missing: " + message, message.contains("нет базы"));
        assertFalse("the key was not found in console_ru.properties",
                message.equals("startup.failed"));
        assertFalse("the message is still the English one", message.contains("could not start"));
    }

    @Test
    public void placeholdersAreFilledInOrder() {
        System.setProperty(ServerLanguage.PROPERTY, "en");
        ServerLanguage.reset();

        String message = ServerLanguage.message("startup.database.path.server", "MySQL", "db.lwc");

        assertTrue(message, message.contains("MySQL"));
        assertTrue(message, message.contains("db.lwc"));
        assertFalse("a placeholder was left in the message: " + message, message.contains("%1%"));
        assertFalse("a placeholder was left in the message: " + message, message.contains("%2%"));
    }

    @Test
    public void everyBundledLanguageHasAGameLocale() {
        // ServerLanguage#isBundled() answers from lang/lwc_<code>.properties, and
        // the console bundle is looked up separately: the two lists have to agree,
        // or a language looks installed and its admin still reads the key
        for (String language : BUNDLED) {
            assertTrue("game locale missing for " + language,
                    ServerLanguage.class.getResourceAsStream("/lang/lwc_" + language + ".properties") != null);
        }
    }

    @Test
    public void aLanguageWithoutConsoleMessagesSpeaksEnglishOne() {
        // only en and ru ship a console bundle; the others get the English lines,
        // never the bare key
        System.setProperty(ServerLanguage.PROPERTY, "de");
        ServerLanguage.reset();

        String message = ServerLanguage.message("startup.schema.version", 7);

        assertFalse("the key came back instead of a message: " + message, message.equals("startup.schema.version"));
        assertTrue(message, message.contains("7"));
    }

    @Test
    public void anUnknownKeyComesBackAsTheKey() {
        System.setProperty(ServerLanguage.PROPERTY, "en");
        ServerLanguage.reset();

        // a log line must never throw, and a missing translation must be visible
        assertEquals("no.such.key", ServerLanguage.message("no.such.key"));
    }
}
