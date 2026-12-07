package com.griefcraft.lwc;

import org.junit.Test;

import java.util.ListResourceBundle;
import java.util.ResourceBundle;

import static org.junit.Assert.assertEquals;

/**
 * Formatting locale messages.
 * <p/>
 * A message may refer to another message ("%cprivate%"), which is looked up
 * through {@link SimpleMessageParser#parseMessage(String, Object...)}. That
 * lookup answers {@code null} for a key the translation does not define -
 * a translation is free to leave an alias out - and the result went straight
 * into {@code String.replace(target, null)}, which throws an NPE out of the
 * message parser, i.e. out of every command that sends such a message.
 */
public class SimpleMessageParserTest {

    private static ResourceBundle bundle(final String key, final String value) {
        return new ListResourceBundle() {
            protected Object[][] getContents() {
                return new Object[][] { { key, value } };
            }
        };
    }

    @Test
    public void aMissingAliasLeavesTheMarkerAlone() {
        // the message uses %cprivate%, the bundle does not define cprivate.basic
        SimpleMessageParser parser = new SimpleMessageParser(bundle("help", "type %cprivate% to lock a chest"));

        // used to throw NullPointerException
        assertEquals("type %cprivate% to lock a chest", parser.parseMessage("help"));
    }

    @Test
    public void aKnownAliasIsReplaced() {
        final ListResourceBundle locale = new ListResourceBundle() {
            protected Object[][] getContents() {
                return new Object[][] {
                        { "help", "type %cprivate% to lock a chest" },
                        { "cprivate.basic", "/private" }
                };
            }
        };

        assertEquals("type /private to lock a chest", new SimpleMessageParser(locale).parseMessage("help"));
    }

    @Test
    public void anUnknownKeyAnswersNothing() {
        assertEquals(null, new SimpleMessageParser(bundle("help", "x")).parseMessage("nope"));
    }

    @Test
    public void bindsAreApplied() {
        SimpleMessageParser parser = new SimpleMessageParser(bundle("message", "hello %player%"));

        assertEquals("hello Notch", parser.parseMessage("message", "player", "Notch"));
        // a null bind value must not throw either
        assertEquals("hello ", parser.parseMessage("message", "player", null));
    }

    @Test
    public void aDanglingBindKeyIsIgnored() {
        SimpleMessageParser parser = new SimpleMessageParser(bundle("message", "hello %player%"));

        // "/lwc admin locale message player" - an odd number of binds: the
        // dangling key is ignored (used to throw IllegalArgumentException) and
        // there is no value to bind, so the marker is left as it is
        assertEquals("hello %player%", parser.parseMessage("message", "player"));
    }
}
