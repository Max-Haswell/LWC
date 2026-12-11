/*
 * Copyright 2011 Tyler Blair. All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification, are
 * permitted provided that the following conditions are met:
 *
 *    1. Redistributions of source code must retain the above copyright notice, this list of
 *       conditions and the following disclaimer.
 *
 *    2. Redistributions in binary form must reproduce the above copyright notice, this list
 *       of conditions and the following disclaimer in the documentation and/or other materials
 *       provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE AUTHOR ''AS IS'' AND ANY EXPRESS OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE AUTHOR OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
 * ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 * The views and conclusions contained in the software and documentation are those of the
 * authors and contributors and should not be interpreted as representing official policies,
 * either expressed or implied, of anybody else.
 */

package com.griefcraft.util;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class StringUtil {

    /**
     * Fast replace one char with another char
     *
     * @param haystack
     * @param find
     * @param replace
     * @return
     */
    public static String fastReplace(String haystack, char find, char replace) {
        if (haystack == null) {
            throw new IllegalArgumentException("Invalid haystack");
        }

        char[] chrarray = haystack.toCharArray();

        for (int index = 0; index < chrarray.length; index++) {
            if (chrarray[index] == find) {
                chrarray[index] = replace;
            }
        }

        return new String(chrarray);
    }

    /**
     * Fast replace a string within a string
     *
     * @param haystack
     * @param needle
     * @param replace
     * @return
     */
    public static String fastReplace(String haystack, String needle, String replace) {
        if (haystack == null) {
            return null;
        }

        // String.replace(null, ...) throws, and the char overload above already
        // treats a null haystack as an error rather than crashing halfway
        if (needle == null) {
            return haystack;
        }

        return haystack.replace(needle, replace);
    }

    /**
     * Capitalize the first letter in a word
     *
     * @param str
     * @return
     */
    public static String capitalizeFirstLetter(String str) {
        if (str == null) {
            // every caller passes an enum's toString(), but the method is public
            // and a null used to throw from length() itself
            return "";
        }

        if (str.length() == 0) {
            return str;
        } else if (str.length() == 1) {
            return str.toUpperCase(Locale.ROOT);
        }

        char[] string = str.toLowerCase(Locale.ROOT).toCharArray();

        // First letter - capatalize it
        string[0] = Character.toUpperCase(string[0]);

        // scan for spaces
        for (int index = 0; index < string.length; index++) {
            if (string[index] == ' ' && index + 1 < string.length) {
                // convert chars after found spaces to uppercase
                string[index + 1] = Character.toUpperCase(string[index + 1]);
            }
        }

        return new String(string);
    }

    /**
     * Encrypt a string using SHA1
     *
     * @param plaintext
     * @return
     */
    public static String encrypt(String plaintext) {
        if (plaintext == null) {
            // new String(byte[]) on a null used to throw a NullPointerException
            // from here, on the "/cunlock" path
            return "";
        }

        MessageDigest md;

        try {
            md = MessageDigest.getInstance("SHA");
            md.update(plaintext.getBytes("UTF-8"));

            final byte[] raw = md.digest();
            return byteArray2Hex(raw);
        } catch (final Exception e) {

        }

        // "" is a hash that no password can ever produce (real hashes are 40 hex
        // characters), which is what makes it safe to fall back to - a failed
        // encrypt() can never be matched by an unlock attempt.
        return "";
    }

    /**
     * Check if the command has the correct flag
     *
     * @param args
     * @param checkFlag
     * @return
     */
    public static boolean hasFlag(String[] args, String checkFlag) {
        // an empty argument list used to throw here: /lwc mode with no argument
        // went through every command module before reaching the one that
        // prints the usage
        if (args == null || args.length == 0) {
            return false;
        }

        String flag = args[0].toLowerCase(Locale.ROOT);
        return flag.equals(checkFlag) || flag.equals("-" + checkFlag);
    }

    /**
     * Check if the command has the correct flag
     *
     * @param command
     * @param checkFlag
     * @return
     */
    public static boolean hasFlag(String command, String checkFlag) {
        if (command == null) {
            return false;
        }

        return command.equals(checkFlag) || command.equals("-" + checkFlag);
    }

    /**
     * Find a flag token anywhere in an argument array, not just at the front.
     * <p/>
     * The admin commands document their extra option at the <b>end</b>
     * (<code>/lwc admin purge &lt;players&gt; [remove]</code>,
     * <code>/lwc admin expire &lt;time&gt; [remove]</code>), but every reader
     * looked at <code>args[1]</code> only. "/lwc admin purge bob remove" then
     * took "remove" for a player name and purged nobody, while
     * "/lwc admin expire 2 weeks remove" only worked because parseTime() skips
     * the words it does not understand.
     *
     * @param args   the arguments
     * @param offset index to start looking at
     * @param flag   the flag, with or without a leading dash
     * @return the index of the flag, or -1
     */
    public static int indexOfFlag(String[] args, int offset, String flag) {
        if (args == null || flag == null) {
            return -1;
        }

        for (int index = Math.max(0, offset); index < args.length; index++) {
            if (hasFlag(args[index], flag)) {
                return index;
            }
        }

        return -1;
    }

    /**
     * Match a value against the constants of an enum, ignoring case.
     * <p/>
     * {@code Enum.valueOf()} throws {@link IllegalArgumentException} for a
     * value it does not know - and every value that reaches the enum lookups in
     * this plugin comes from a config file or a permission node, i.e. from text
     * an owner can mistype. That exception is not caught by the surrounding
     * "expected a number" handlers, so one bad word in iconomy.yml escaped the
     * protection registration handler as an internal error.
     *
     * @param type  the enum class
     * @param value the text to match, may be null
     * @param <E>   the enum type
     * @return the matching constant, or null
     */
    public static <E extends Enum<E>> E parseEnum(Class<E> type, String value) {
        if (type == null || value == null) {
            return null;
        }

        String name = value.trim();

        if (name.isEmpty()) {
            return null;
        }

        for (E constant : type.getEnumConstants()) {
            if (constant.name().equalsIgnoreCase(name)) {
                return constant;
            }
        }

        return null;
    }

    /**
     * Copy an argument array without the entry at the given index.
     *
     * @param args  the arguments
     * @param index the index to leave out, -1 for "none"
     * @return a new array; the input is never modified
     */
    public static String[] removeIndex(String[] args, int index) {
        if (args == null) {
            return new String[0];
        }

        if (index < 0 || index >= args.length) {
            return args.clone();
        }

        String[] copy = new String[args.length - 1];
        System.arraycopy(args, 0, copy, 0, index);
        System.arraycopy(args, index + 1, copy, index, args.length - index - 1);

        return copy;
    }

    /**
     * Join an array into a String, where the array values are delimited by spaces.
     *
     * @param arr
     * @return
     */
    public static String join(String[] arr) {
        return join(arr, 0);
    }

    /**
     * Split a string on a literal separator.
     * <p/>
     * {@link String#split(String)} takes a regular expression, and the argument
     * handed to it here is always something the user typed: the password, the
     * access list and the protection type of {@code /lwc -c <type> <data>} come
     * in as one already-split argument (see {@code LWCPlugin.onCommand}, which
     * builds {@code ("password " + argString).split(" ")}), and a password such
     * as {@code a.*b} then threw PatternSyntaxException out of the interaction
     * handler. A password like {@code "a|" + x} was silently cut in two, so only
     * part of it was hashed and stored - a protection whose password nobody
     * could ever type again.
     * <p/>
     * The separator is matched literally, one entry per occurrence, and
     * trailing empty entries are kept so the entry count stays predictable for
     * the caller.
     *
     * @param value     the text to split, may be null
     * @param separator the literal separator, not a regular expression
     * @return the pieces, never null
     */
    public static String[] splitLiteral(String value, String separator) {
        List<String> parts = new ArrayList<String>();

        if (value == null) {
            return parts.toArray(new String[parts.size()]);
        }

        if (separator == null || separator.isEmpty()) {
            parts.add(value);
            return parts.toArray(new String[parts.size()]);
        }

        int from = 0;
        int at;

        while ((at = value.indexOf(separator, from)) >= 0) {
            parts.add(value.substring(from, at));
            from = at + separator.length();
        }

        parts.add(value.substring(from));

        return parts.toArray(new String[parts.size()]);
    }

    /**
     * Join an array into a String, where the array values are delimited by spaces, starting at the given offset.
     *
     * @param arr
     * @param offset
     * @return
     */
    public static String join(String[] arr, int offset) {
        return join(arr, offset, " ");
    }

    /**
     * Join an array into a String, where the array values are delimited by the given string, starting at the given offset.
     *
     * @param arr
     * @param offset
     * @param delim
     * @return
     */
    public static String join(String[] arr, int offset, String delim) {
        String str = "";

        if (arr == null || arr.length == 0) {
            return str;
        }

        // an offset past the end used to answer "" silently, and a negative one
        // threw ArrayIndexOutOfBoundsException: both come from command parsing,
        // where the caller has already checked the argument count, so neither may
        // turn into a wrong string or an exception
        if (offset < 0) {
            offset = 0;
        }

        if (offset >= arr.length) {
            return str;
        }

        for (int i = offset; i < arr.length; i++) {
            str += arr[i] + delim;
        }

        return str.trim();
    }

    /**
     * Transform a string into one char
     *
     * @param str The string to transform
     * @param chr The char to transform all chars to (ie '*')
     * @return the transformed string
     */
    public static String transform(String str, char chr) {
        if (str == null) {
            return "";
        }

        char[] charArray = str.toCharArray();

        for (int i = 0; i < charArray.length; i++) {
            charArray[i] = chr;
        }

        return new String(charArray);
    }

    /**
     * Convert a byte array to hex
     *
     * @param hash the hash to convert
     * @return the converted hash
     */
    private static String byteArray2Hex(byte[] hash) {
        // The Formatter owns a StringBuilder-ish buffer and was never closed; it
        // is created on every encrypt() call. StringBuilder does the same job and
        // leaks nothing.
        StringBuilder builder = new StringBuilder(hash.length * 2);

        for (final byte b : hash) {
            builder.append(String.format("%02x", b & 0xFF));
        }

        return builder.toString();
    }

}
