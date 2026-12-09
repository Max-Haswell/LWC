package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;

/**
 * {@code String.split()} takes a regular expression, and every caller of
 * {@link StringUtil#splitLiteral(String, String)} hands it text a player typed:
 * the password of {@code /lwc -c password <password>}, the access list of
 * {@code /cmodify}, a player name in {@code /lwc admin purge}, a value of
 * {@code /lwc admin locale}. A password such as {@code a.*b} therefore threw
 * PatternSyntaxException out of the interaction handler, and {@code a|b} was
 * silently split in two, so only part of the password was stored.
 * <p/>
 * The replacement has to behave like the plain split for ordinary text and keep
 * every entry that is not a separator.
 */
public class SplitLiteralTest {

    @Test
    public void ordinaryTextIsSplitTheSameWay() {
        assertArrayEquals(new String[]{"password", "hunter2"},
                StringUtil.splitLiteral("password hunter2", " "));
        assertArrayEquals(new String[]{"private", "notch", "builders"},
                StringUtil.splitLiteral("private notch builders", " "));
    }

    @Test
    public void regexCharactersInTheValueAreNotAPattern() {
        // this is the case that used to throw PatternSyntaxException
        assertArrayEquals(new String[]{"password", "a.*b"},
                StringUtil.splitLiteral("password a.*b", " "));

        // and the one that used to be split in the wrong place: "a|b" is one
        // password, not two names
        assertArrayEquals(new String[]{"password", "a|b"},
                StringUtil.splitLiteral("password a|b", " "));

        assertArrayEquals(new String[]{"password", "(unclosed"},
                StringUtil.splitLiteral("password (unclosed", " "));

        assertArrayEquals(new String[]{"password", "50$[]{}\\^+"},
                StringUtil.splitLiteral("password 50$[]{}\\^+", " "));
    }

    @Test
    public void separatorItselfIsLiteral() {
        // "." would be a wildcard as a pattern
        assertArrayEquals(new String[]{"a", "b", "c"},
                StringUtil.splitLiteral("a.b.c", "."));
    }

    @Test
    public void emptyAndMissingInputIsSafe() {
        assertArrayEquals(new String[0], StringUtil.splitLiteral(null, " "));
        assertArrayEquals(new String[]{"one"}, StringUtil.splitLiteral("one", null));
        assertArrayEquals(new String[]{"one"}, StringUtil.splitLiteral("one", ""));

        // the leading separator of the alias arguments ("password " + "") is
        // real: the type is the first entry and the data is empty
        assertArrayEquals(new String[]{"password", ""},
                StringUtil.splitLiteral("password ", " "));

        // an empty value with an empty separator is one (empty) entry, not none
        assertArrayEquals(new String[]{""}, StringUtil.splitLiteral("", ""));
    }

    @Test
    public void noSeparatorGivesTheWholeValue() {
        assertArrayEquals(new String[]{"hunter2"}, StringUtil.splitLiteral("hunter2", " "));
    }
}
