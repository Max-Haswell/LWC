package com.griefcraft.util;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Guards the decision behind the update notice: the console line is printed only
 * when the published release is newer than the running build.
 */
public class VersionTest {

    @Test
    public void releaseIsNewerThanOlderBuild() {
        assertTrue(new Version("4.5.9").newerThan(new Version("4.5.8")));
        assertTrue(new Version("4.6.0").newerThan(new Version("4.5.8")));
        assertTrue(new Version("5.0.0").newerThan(new Version("4.9.9")));
    }

    @Test
    public void sameVersionIsNotAnUpdate() {
        assertFalse(new Version("4.5.8").newerThan(new Version("4.5.8")));
    }

    @Test
    public void patchNumbersCompareNumerically() {
        // a string comparison would call 4.5.10 older than 4.5.9
        assertTrue(new Version("4.5.10").newerThan(new Version("4.5.9")));
        assertFalse(new Version("4.5.9").newerThan(new Version("4.5.10")));
    }

    @Test
    public void tagPrefixAndGitSuffixAreIgnored() {
        assertFalse(new Version("v4.5.8").newerThan(new Version("4.5.8")));
        assertFalse(new Version("4.5.8-git-abc123").newerThan(new Version("4.5.8")));
    }
}
