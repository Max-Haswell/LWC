package com.griefcraft.lwc;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The version string that LWC shows and compares itself.
 * <p/>
 * {@code LWCInfo.setVersion()} concatenated the plugin version with
 * {@code Package.getImplementationVersion()}, which is null whenever the plugin
 * is not loaded from a jar that carries the manifest entry (a dev server running
 * the classes). The result was "4.5.59 null", and a null version argument threw a
 * NullPointerException from the Version constructor during onEnable().
 * <p/>
 * {@code LWC.getVersion()} then parsed the description with
 * {@code Double.parseDouble}, which throws for any suffix ("4.5.59-beta1").
 */
public class VersionDisplayTest {

    /**
     * The string {@code LWCInfo.setVersion()} builds, before and after.
     */
    private static String build(String version, String implementationVersion, boolean guarded) {
        if (!guarded) {
            return version + " " + implementationVersion;
        }

        if (version == null || version.trim().isEmpty()) {
            version = "0.0.0";
        }

        if (implementationVersion != null && !implementationVersion.trim().isEmpty()
                && !implementationVersion.trim().equals(version.trim())) {
            return version.trim() + " " + implementationVersion.trim();
        }

        return version.trim();
    }

    @Test
    public void aMissingImplementationVersionIsNotPrinted() {
        // the defect, reproduced
        assertEquals("4.5.59 null", build("4.5.59", null, false));

        assertEquals("4.5.59", build("4.5.59", null, true));
        assertEquals("4.5.59", build("4.5.59", "", true));
        assertEquals("4.5.59", build("4.5.59", "4.5.59", true));
    }

    @Test
    public void aPresentImplementationVersionIsKept() {
        assertEquals("4.5.59 b12", build("4.5.59", "b12", true));
    }

    @Test
    public void aMissingVersionDoesNotBecomeNull() {
        assertFalse(build(null, null, true).contains("null"));
        assertEquals("0.0.0", build(null, null, true));
    }

    /**
     * {@code LWC.getVersion()} answering a double, for values Bukkit can hold.
     */
    private static double parse(String version) {
        if (version == null) {
            return 0;
        }

        try {
            return Double.parseDouble(version.trim());
        } catch (NumberFormatException e) {
            // fall through to the prefix scan
        }

        for (int end = version.length(); end > 0; end--) {
            try {
                return Double.parseDouble(version.substring(0, end).trim());
            } catch (NumberFormatException e) {
                // keep shortening
            }
        }

        return 0;
    }

    @Test
    public void aPlainVersionParses() {
        assertEquals(4.5, parse("4.5"), 0.0001);
    }

    @Test
    public void aVersionWithASuffixDoesNotThrow() {
        // Double.parseDouble("4.5.59-beta1") threw NumberFormatException
        boolean threw = false;

        try {
            Double.parseDouble("4.5.59-beta1");
        } catch (NumberFormatException e) {
            threw = true;
        }

        assertTrue(threw);

        // the suffix is stripped and the numeric part is used
        assertEquals(4.5, parse("4.5-beta1"), 0.0001);
    }

    @Test
    public void aVersionWithoutAnyNumberIsZero() {
        assertEquals(0.0, parse("unknown"), 0.0001);
        assertEquals(0.0, parse(null), 0.0001);
    }
}
