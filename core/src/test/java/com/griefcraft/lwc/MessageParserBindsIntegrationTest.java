package com.griefcraft.lwc;

import org.junit.Test;

import java.util.Enumeration;
import java.util.Properties;
import java.util.ResourceBundle;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

/**
 * Formatting a locale message with its binds.
 * <p/>
 * The parser looked safe because the bind map happily stores a {@code null}
 * value - but the line that applies the binds called {@code toString()} on it,
 * so any caller passing a possibly-missing player name got a
 * {@code NullPointerException} out of the message parser, i.e. out of whatever
 * was running at the time (a command, a block interaction, a hopper transfer).
 * <p/>
 * No server is involved: the bundle is a plain {@link Properties} table.
 */
public class MessageParserBindsIntegrationTest {

    private static ResourceBundle bundle(final Properties properties) {
        return new ResourceBundle() {
            @SuppressWarnings({"unchecked", "rawtypes"})
            public Enumeration<String> getKeys() {
                // the stub JUnit/compiler used here does not allow the cast in
                // the return statement, so go through a raw local like the real
                // ResourceBundle does internally only ever exposes Strings
                Enumeration raw = properties.keys();

                return (Enumeration<String>) raw;
            }

            protected Object handleGetObject(String key) {
                return properties.getProperty(key);
            }
        };
    }

    private static SimpleMessageParser parser(String key, String value) {
        Properties properties = new Properties();
        properties.setProperty(key, value);

        return new SimpleMessageParser(bundle(properties));
    }

    @Test
    public void nullBindValueDoesNotThrow() {
        SimpleMessageParser parser = parser("hello", "Hello %name%");

        // this used to throw NullPointerException from the bind loop
        assertEquals("Hello ", parser.parseMessage("hello", "name", null));
    }

    @Test
    public void presentBindValueIsSubstituted() {
        SimpleMessageParser parser = parser("hello", "Hello %name%!");

        assertEquals("Hello Notch!", parser.parseMessage("hello", "name", "Notch"));
    }

    @Test
    public void unknownKeyReturnsNull() {
        SimpleMessageParser parser = parser("hello", "Hello");

        assertNull(parser.parseMessage("not.a.key"));
    }

    @Test
    public void unboundPlaceholderIsLeftAlone() {
        SimpleMessageParser parser = parser("hello", "Hello %name% at %where%");

        assertEquals("Hello Notch at %where%", parser.parseMessage("hello", "name", "Notch"));
    }

    /**
     * Two different bindings must not share a cached message. The cache key was
     * built by concatenating the values with no separator, so ("ab","c") and
     * ("a","bc") produced the same key and the second message was answered with
     * the first one's text.
     */
    @Test
    public void differentBindsDoNotShareACacheEntry() {
        SimpleMessageParser parser = parser("mixed", "A%x%|B%y%");

        assertEquals("Aab|Bc", parser.parseMessage("mixed", "x", "ab", "y", "c"));
        assertEquals("Aa|Bbc", parser.parseMessage("mixed", "x", "a", "y", "bc"));
    }
}
