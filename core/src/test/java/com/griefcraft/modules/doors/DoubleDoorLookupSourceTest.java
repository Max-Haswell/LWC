package com.griefcraft.modules.doors;

import org.junit.Assume;
import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * How {@code DoorsModule.getDoubleDoor()} picks the other half of a double door.
 * <p/>
 * Both halves of a double door are vanilla doors, so looking the neighbour up by
 * <b>material</b> alone found any door next to the clicked one: the block above
 * a door in a corner (a door half, top bit <code>0x8</code>) or a door facing
 * another way. {@code changeDoorStates()} then flipped the open bit on it, so a
 * door nobody touched opened or closed with it.
 * <p/>
 * The modded branch already matched id, both bottom halves and the facing; the
 * vanilla branch now uses the same rule ({@code DoorMatcher.isDoubleDoorPartner},
 * tested in {@code ModdedDoorTest}). There is no seam that runs this against a
 * live world, so the check is a source scan.
 */
public class DoubleDoorLookupSourceTest {

    @Test
    public void theVanillaHalfIsMatchedByDataBitsNotOnlyByMaterial() throws Exception {
        String body = method(read(module()), "private Block getDoubleDoor(Block block)");

        assertFalse("getDoubleDoor() still looks the neighbour up with findAdjacentBlock(): that "
                        + "compares the material only, so a door half above a door in a corner or a "
                        + "door with another facing was toggled as if it were the other half",
                body.contains("findAdjacentBlock("));

        String rule = "isDoubleDoorPartner(";
        int first = body.indexOf(rule);
        int second = first < 0 ? -1 : body.indexOf(rule, first + rule.length());

        assertTrue("the modded branch no longer uses the shared double door rule", first > 0);

        assertTrue("the vanilla branch does not use the shared double door rule: both halves of a "
                        + "double door are plain doors, so matching them by material alone opened a "
                        + "door half in a corner or a door with another facing together with this one",
                second > first);
    }

    private static File module() {
        for (String prefix : new String[]{"", ".." + File.separator, ".." + File.separator + ".." + File.separator}) {
            File file = new File(prefix + "core" + File.separator + "src" + File.separator + "main"
                    + File.separator + "java" + File.separator + "com" + File.separator + "griefcraft"
                    + File.separator + "modules" + File.separator + "doors" + File.separator + "DoorsModule.java");

            if (file.isFile()) {
                return file;
            }
        }

        System.out.println("DoubleDoorLookupSourceTest: DoorsModule.java not found - nothing to scan");
        Assume.assumeTrue(false);

        return null;
    }

    private static String read(File file) throws Exception {
        FileInputStream input = new FileInputStream(file);
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        try {
            byte[] buffer = new byte[8192];
            int length;

            while ((length = input.read(buffer)) > 0) {
                output.write(buffer, 0, length);
            }
        } finally {
            input.close();
        }

        return new String(output.toByteArray(), "UTF-8");
    }

    /**
     * @return the body of the method, from its first brace to the matching one
     */
    private static String method(String source, String signature) {
        int open = source.indexOf(signature);

        if (open < 0) {
            throw new IllegalStateException(signature + " not found - the scan would prove nothing");
        }

        open = source.indexOf('{', open);
        int depth = 0;

        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);

            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;

                if (depth == 0) {
                    return source.substring(open, i + 1);
                }
            }
        }

        throw new IllegalStateException(signature + " has no closing brace");
    }
}
