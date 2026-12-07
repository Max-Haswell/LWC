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

package com.griefcraft.lwc;

import com.griefcraft.util.Colors;
import com.griefcraft.util.StringUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.ConcurrentHashMap;

public class SimpleMessageParser implements MessageParser {

    /**
     * The i18n localization bundle
     */
    private final ResourceBundle locale;

    /**
     * How many bound messages are cached before the cache is dropped.
     * <p/>
     * The keys hold the bind values, i.e. player names and block coordinates, so
     * without a limit the map grows for as long as the server runs.
     */
    private static final int BIND_CACHE_LIMIT = 4096;

    /**
     * Cached messages. Messages are also parsed from asynchronous threads (the
     * admin cleanup and backup tasks send locale messages), so the caches have to
     * be thread safe - a plain HashMap could be corrupted by the concurrent
     * writes.
     */
    private final Map<String, String> basicMessageCache = new ConcurrentHashMap<String, String>();

    /**
     * A heavy cache that includes binds.
     */
    private final Map<String, String> bindMessageCache = new ConcurrentHashMap<String, String>();

    public SimpleMessageParser(ResourceBundle locale) {
        this.locale = locale;
    }

    public String parseMessage(String key, Object... args) {
        key = StringUtil.fastReplace(key, ' ', '_');

        // For the bind cache
        String cacheKey = key;

        // add the arguments to the cache key. The values are separated (and
        // their length recorded) because a plain concatenation collides:
        // ("ab","c") and ("a","bc") used to produce the same key, and the second
        // message was then answered with the first one's formatted text.
        if (args != null && args.length > 0) {
            for (Object argument : args) {
                // a bind value is allowed to be null (several callers pass a
                // possibly-missing player name); toString() on it used to throw
                // out of the message parser, i.e. out of the command
                String part = argument == null ? "null" : argument.toString();

                cacheKey += part.length() + ":" + part + "|";
            }
        }

        if (bindMessageCache.containsKey(cacheKey)) {
            return bindMessageCache.get(cacheKey);
        }

        if (!locale.containsKey(key)) {
            // an unknown color marker, or a typo, reaches this in a translation:
            // the "locales" admin command prints the raw key in that case, but
            // the parser itself has always answered with nothing to send
            return null;
        }

        Map<String, Object> bind = parseBinds(args);
        String value = basicMessageCache.get(key);

        if (value == null) {
            value = locale.getString(key);

            // apply colors
            for (String colorKey : Colors.localeColors.keySet()) {
                String color = Colors.localeColors.get(colorKey);

                if (value.contains(colorKey)) {
                    value = StringUtil.fastReplace(value, colorKey, color);
                }
            }

            // Apply aliases
            String[] aliasvars = new String[]{"cprivate", "cpublic", "cpassword", "cmodify", "cunlock", "cinfo", "cremove"};

            // apply command name modification depending on menu style
            for (String alias : aliasvars) {
                String replace = "%" + alias + "%";

                if (!value.contains(replace)) {
                    continue;
                }

                String localeName = alias + ".basic";
                String aliasValue = parseMessage(localeName);

                // a translation does not have to define every alias: the lookup
                // answers null then, and String.replace(x, null) throws an NPE
                // out of the message parser - i.e. out of every command that
                // sends a message containing the alias
                if (aliasValue != null) {
                    value = value.replace(replace, aliasValue);
                }
            }

            // Cache it
            basicMessageCache.put(key, value);
        }

        // apply binds
        for (String bindKey : bind.keySet()) {
            Object object = bind.get(bindKey);

            // a bind value may be null: callers pass possibly-missing player
            // names, and object.toString() there threw a NullPointerException
            // out of the message parser, i.e. out of whatever was running
            value = StringUtil.fastReplace(value, "%" + bindKey + "%", object == null ? "" : object.toString());
        }

        // include the binds
        if (bindMessageCache.size() >= BIND_CACHE_LIMIT) {
            bindMessageCache.clear();
        }

        bindMessageCache.put(cacheKey, value);
        return value;
    }

    /**
     * Convert an even-lengthed argument array to a map containing String keys i.e parseBinds("Test", null, "Test2", obj) = Map().put("test", null).put("test2", obj)
     *
     * @param args
     * @return
     */
    private Map<String, Object> parseBinds(Object... args) {
        Map<String, Object> bind = new HashMap<String, Object>();

        if (args == null || args.length < 2) {
            return bind;
        }

        // An odd length used to throw IllegalArgumentException, which came out of
        // the message parser and aborted whatever was running - including
        // "/lwc admin locale <key> <args>", which forwards whatever the admin
        // typed after the key. A message that cannot be formatted must never
        // take the command with it: the dangling key is simply ignored, and the
        // message is sent with the binds that were complete.
        for (int index = 0; index + 1 < args.length; index += 2) {
            if (args[index] == null) {
                continue;
            }

            bind.put(args[index].toString(), args[index + 1]);
        }

        return bind;
    }

}
