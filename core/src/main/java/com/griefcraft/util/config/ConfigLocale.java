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

package com.griefcraft.util.config;

/**
 * Set the language in a config template without losing its comments.
 * <p/>
 * The templates LWC ships are meant to be read: every key has an explanation
 * above it. {@link Configuration#save()} writes the parsed YAML back, i.e. it
 * keeps the values and throws the explanations away - so the one change LWC has
 * to make in a freshly extracted <code>core.yml</code> (the <code>locale:</code>
 * of a server that was started with <code>-Dhaswellcore.language=ru</code>) is
 * done on the text instead.
 */
public final class ConfigLocale {

    private ConfigLocale() {
    }

    /**
     * Rewrite the <code>core.locale</code> value of a core.yml template.
     * <p/>
     * Only the <code>locale:</code> line inside the <code>core:</code> section is
     * touched; comments, order, indentation and the line endings of the file are
     * kept as they are.
     *
     * @param content  the template
     * @param language the language to write
     * @return the updated template, or the original one when it has no such key
     */
    public static String withLocale(String content, String language) {
        if (content == null || language == null || language.trim().isEmpty()) {
            return content;
        }

        int core = sectionStart(content, "core:");

        if (core < 0) {
            return content;
        }

        // only a real key line counts: a comment mentioning the setting is not
        // one, and neither is the same word inside another value. The scan starts
        // after the "core:" header and stops at the next top-level line.
        int key = -1;
        int lineStart = lineEnd(content, core);

        while (lineStart < content.length()) {
            if (content.charAt(lineStart) == '\n') {
                lineStart++;
            }

            int stop = lineEnd(content, lineStart);
            String line = content.substring(lineStart, stop);
            boolean indented = content.startsWith(" ", lineStart) || content.startsWith("\t", lineStart);

            if (indented && line.trim().startsWith("locale:")) {
                key = lineStart + line.indexOf("locale:");
                break;
            }

            // a key of another section (or of the file) ends the search
            if (!indented && !line.trim().isEmpty() && !line.trim().startsWith("#")) {
                break;
            }

            lineStart = stop;
        }

        if (key < 0) {
            return content;
        }

        lineStart = content.lastIndexOf('\n', key) + 1;

        int lineBreak = content.indexOf('\n', key);
        String ending = "\n";
        int lineStop;

        if (lineBreak < 0) {
            lineStop = content.length();
        } else {
            // keep CRLF files CRLF
            ending = lineBreak > 0 && content.charAt(lineBreak - 1) == '\r' ? "\r\n" : "\n";
            lineStop = lineBreak + 1;
        }

        String indent = content.substring(lineStart, key);

        return content.substring(0, lineStart) + indent + "locale: " + language.trim() + ending
                + content.substring(lineStop);
    }

    /**
     * The end of the line that starts at the given index.
     *
     * @param content the file
     * @param from    the line start
     * @return the index of the line break, or the end of the file
     */
    private static int lineEnd(String content, int from) {
        int index = content.indexOf('\n', from);

        return index < 0 ? content.length() : index;
    }

    /**
     * The index of a top-level (unindented) <code>key:</code> line.
     *
     * @param content the file
     * @param section the section header
     * @return its index, or -1
     */
    private static int sectionStart(String content, String section) {
        if (content.startsWith(section)) {
            return 0;
        }

        int index = content.indexOf("\n" + section);

        return index < 0 ? -1 : index + 1;
    }

}
