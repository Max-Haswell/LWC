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

package com.griefcraft.util.locale;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;
import java.util.Locale;

/**
 * The language of the server, as the JVM was started with it.
 * <p/>
 * HaswellCore (and any launcher that supports it) passes
 * <code>-Dhaswellcore.language=ru</code>, and the whole point of that setting is
 * that everything the server prints is in one language. LWC ignored it: the
 * console messages were English constants and the shipped <code>core.yml</code>
 * always said <code>locale: en</code>, so a Russian server came up half
 * translated - the config was English, and every startup failure was English
 * while the in-game messages were Russian.
 * <p/>
 * The order used here is: the system property, then the standard
 * <code>user.language</code> the JVM already sets from the server's locale, and
 * otherwise English. Only a language LWC actually ships a translation for is
 * accepted - anything else would make ResourceBundle fall back to the English
 * bundle and look like the setting was ignored.
 */
public final class ServerLanguage {

    /**
     * The system property a HaswellCore-based server passes the language in
     */
    public static final String PROPERTY = "haswellcore.language";

    /**
     * The language used when nothing (usable) was configured
     */
    public static final String DEFAULT = "en";

    /**
     * The language of the JVM start, resolved once (the property cannot change).
     */
    private static String jvmLanguage;

    /**
     * Guards against re-entering the config while the config is being read: a
     * broken core.yml is logged through this class, and looking the file up again
     * from that log line would recurse.
     */
    private static final ThreadLocal<Boolean> RESOLVING = new ThreadLocal<Boolean>();

    private ServerLanguage() {
    }

    /**
     * @return the language LWC should speak: "ru", "de", ... or "en"
     */
    public static synchronized String get() {
        // 1. an explicit launch flag wins: it is the server owner stating what the
        //    server speaks, and HaswellCore passes core.yml's own default from it
        String language = fromProperty();

        if (language != null) {
            return language;
        }

        // 2. then core.locale: that is what the in-game messages already use, and
        //    the console lines about the database and the schema have to agree with
        //    them. Without this, "core.locale: ru" gave Russian replies to players
        //    and English errors to the admin in the same log file.
        language = fromConfiguration();

        if (language != null) {
            return language;
        }

        // 3. otherwise the JVM's own language, and finally English
        return jvmLanguage == null ? DEFAULT : jvmLanguage;
    }

    /**
     * The language configured by the launch flags, if it is usable.
     *
     * @return the language code, or null when nothing usable was configured
     */
    private static String fromProperty() {
        if (jvmLanguage == null) {
            String configured = System.getProperty(PROPERTY);
            String resolved;

            if (configured != null) {
                String candidate = normalise(configured);
                // An explicit language that LWC has no translation for falls back
                // to English on purpose: silently using the JVM's language instead
                // would make "-Dhaswellcore.language=xx" look like it did
                // something.
                resolved = isBundled(candidate) ? candidate : DEFAULT;

                jvmLanguage = resolved;
                return resolved;
            }

            String jvm = normalise(System.getProperty("user.language"));
            jvmLanguage = isBundled(jvm) ? jvm : DEFAULT;

            // the property was absent, so its answer is null and the config below
            // still gets its say - jvmLanguage only caches the fallback
            return null;
        }

        // the property was set: its answer does not depend on anything else
        return System.getProperty(PROPERTY) == null ? null : jvmLanguage;
    }

    /**
     * The language configured in core.yml, if it is usable.
     *
     * @return the language code, or null
     */
    private static String fromConfiguration() {
        if (Boolean.TRUE.equals(RESOLVING.get())) {
            return null;
        }

        RESOLVING.set(Boolean.TRUE);

        try {
            com.griefcraft.util.config.Configuration core = com.griefcraft.util.config.Configuration.getLoaded().get("core.yml");

            if (core == null) {
                return null;
            }

            String locale = normalise(core.getString("core.locale"));

            return isBundled(locale) ? locale : null;
        } catch (RuntimeException e) {
            // a config being reloaded, a half-written node: the language is not
            // worth an exception in a log line
            return null;
        } finally {
            RESOLVING.remove();
        }
    }

    /**
     * Forget the resolved language (used by the tests, and by nothing else).
     */
    public static synchronized void reset() {
        jvmLanguage = null;
    }

    /**
     * TRUE when this language has a bundled translation of its own.
     *
     * @param language the language code, may be null
     * @return TRUE if <code>lang/lwc_&lt;language&gt;.properties</code> exists
     */
    public static boolean isBundled(String language) {
        if (language == null || language.trim().isEmpty()) {
            return false;
        }

        String name = "/lang/lwc_" + language.trim().toLowerCase(Locale.ROOT) + ".properties";

        return ServerLanguage.class.getResource(name) != null;
    }

    /**
     * Read a message of LWC's own console bundle in the server's language.
     * <p/>
     * This is for the lines that are printed before (or without) the normal
     * locale machinery: the startup failure path, the schema steps of the
     * database, the "I could not read the config" notices. The in-game messages
     * keep using <code>lang/lwc_*.properties</code> through
     * {@link com.griefcraft.lwc.MessageParser}.
     *
     * @param key  the key in <code>lang/console_&lt;language&gt;.properties</code>
     * @param args values for the %1%, %2%, ... placeholders, may be empty
     * @return the message, or the key itself when the bundle does not have it
     */
    public static String message(String key, Object... args) {
        ResourceBundle bundle = bundle();

        // ResourceBundle#getString(String, String) does not exist on Java 8, which
        // is what LWC is built for: a missing key answers the key itself
        String value = bundle.containsKey(key) ? bundle.getString(key) : key;

        for (int index = 0; index < args.length; index++) {
            value = value.replace("%" + (index + 1) + "%", args[index] == null ? "" : args[index].toString());
        }

        return value;
    }

    /**
     * The console bundle of the server's language, loaded once.
     *
     * @return the bundle, never null (an unreadable one is simply empty, so the
     *         caller falls back to the key)
     */
    private static ResourceBundle bundle() {
        String name = "/lang/console_" + get() + ".properties";
        InputStream stream = ServerLanguage.class.getResourceAsStream(name);

        if (stream == null) {
            // a language without its own console bundle speaks the default one
            stream = ServerLanguage.class.getResourceAsStream("/lang/console_" + DEFAULT + ".properties");
        }

        if (stream == null) {
            return empty();
        }

        try {
            return new PropertyResourceBundle(new InputStreamReader(stream, "UTF-8"));
        } catch (IOException e) {
            // cannot happen for a jar resource, but a broken one must not throw
            // out of a log line
            return empty();
        } finally {
            try {
                stream.close();
            } catch (IOException e) {
            }
        }
    }

    /**
     * Reduce a configured value to the bare language code ("ru_RU" -> "ru").
     *
     * @param value the configured value, may be null
     * @return the language code, never null
     */
    private static String normalise(String value) {
        if (value == null) {
            return "";
        }

        String language = value.trim().toLowerCase(Locale.ROOT);

        int separator = language.indexOf('_');

        if (separator < 0) {
            separator = language.indexOf('-');
        }

        if (separator > 0) {
            language = language.substring(0, separator);
        }

        return language;
    }


    /**
     * An empty bundle: every lookup then answers the key itself.
     *
     * @return an empty resource bundle
     */
    private static ResourceBundle empty() {
        try {
            return new PropertyResourceBundle(new java.io.StringReader(""));
        } catch (IOException e) {
            // StringReader does not throw; a bundle that cannot be built is not
            // worth a crash in a log line either
            throw new IllegalStateException(e);
        }
    }

}
