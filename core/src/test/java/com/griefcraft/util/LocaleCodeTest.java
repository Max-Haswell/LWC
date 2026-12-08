package com.griefcraft.util;

import com.griefcraft.util.locale.LocaleUtil;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * Language codes that are missing or not a real code.
 * <p/>
 * {@code iso639ToEnglish()} did {@code iso639.toLowerCase()} straight away, so a
 * locale setting that is empty (or a plugin that asks with null) threw a
 * NullPointerException out of the lookup instead of falling back to English - the
 * documented behaviour of the method.
 */
public class LocaleCodeTest {

    @Test
    public void aNullCodeFallsBackToEnglish() {
        assertEquals("English", LocaleUtil.iso639ToEnglish(null));
    }

    @Test
    public void anEmptyCodeFallsBackToEnglish() {
        assertEquals("English", LocaleUtil.iso639ToEnglish(""));
        assertEquals("English", LocaleUtil.iso639ToEnglish("   "));
    }

    @Test
    public void realCodesStillResolve() {
        assertEquals("German", LocaleUtil.iso639ToEnglish("de"));
        assertEquals("German", LocaleUtil.iso639ToEnglish("DE"));
        assertEquals("Russian", LocaleUtil.iso639ToEnglish(" ru "));
    }

    @Test
    public void anUnknownCodeIsEnglish() {
        assertEquals("English", LocaleUtil.iso639ToEnglish("xx"));
    }
}
