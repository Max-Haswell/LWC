package com.griefcraft.util.locale;

import org.junit.Test;

import java.util.Collections;
import java.util.Enumeration;
import java.util.ListResourceBundle;
import java.util.ResourceBundle;

import static org.junit.Assert.assertEquals;

/**
 * Overriding messages from other plugins.
 * <p/>
 * {@link LWCResourceBundle} keeps its extension bundles in a list and asks each
 * of them for a key before falling back to its parent. The
 * {@code catch (MissingResourceException)} that guards that lookup used to sit
 * *outside* the loop:
 *
 * <pre>
 * try {
 *     for (ResourceBundle bundle : extensionBundles) { ... }
 * } catch (MissingResourceException e) { }
 * </pre>
 *
 * so as soon as the first extension bundle did not define the key, the
 * exception ended the whole loop and every later bundle was skipped.
 */
public class LWCResourceBundleTest {

    /**
     * The bare minimum a bundle must implement.
     */
    private static ResourceBundle bundle(final String key, final String value) {
        return new ListResourceBundle() {
            protected Object[][] getContents() {
                return new Object[][] { { key, value } };
            }
        };
    }

    private static ResourceBundle emptyBundle() {
        return new ListResourceBundle() {
            protected Object[][] getContents() {
                return new Object[0][0];
            }
        };
    }

    private static ResourceBundle parentBundle() {
        return new ListResourceBundle() {
            protected Object[][] getContents() {
                return new Object[][] { { "only.parent", "parent value" } };
            }
        };
    }

    @Test
    public void aMissingKeyInTheFirstBundleDoesNotHideTheSecond() {
        LWCResourceBundle bundle = new LWCResourceBundle(parentBundle());

        // the first bundle has no "text", the second one defines it
        bundle.addExtensionBundle(emptyBundle());
        bundle.addExtensionBundle(bundle("text", "from the second"));

        // used to reach the parent and answer the parent's value (or fail)
        assertEquals("from the second", bundle.getObject("text"));
    }

    @Test
    public void everyBundleIsAskedInOrder() {
        LWCResourceBundle bundle = new LWCResourceBundle(parentBundle());

        bundle.addExtensionBundle(bundle("text", "first"));
        bundle.addExtensionBundle(bundle("text", "second"));

        assertEquals("first", bundle.getObject("text"));
    }

    @Test
    public void theParentIsStillTheFallback() {
        LWCResourceBundle bundle = new LWCResourceBundle(parentBundle());

        bundle.addExtensionBundle(emptyBundle());

        assertEquals("parent value", bundle.getObject("only.parent"));
    }

    @Test
    public void theKeysOfEveryBundleAreListed() {
        LWCResourceBundle bundle = new LWCResourceBundle(parentBundle());

        bundle.addExtensionBundle(bundle("text", "first"));
        bundle.addExtensionBundle(bundle("other", "second"));

        Enumeration<String> keys = bundle.getKeys();

        assertEquals(3, Collections.list(keys).size());
    }
}
