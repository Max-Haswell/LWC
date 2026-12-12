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

import com.griefcraft.lwc.LWC;
import com.griefcraft.lwc.LWCInfo;
import com.griefcraft.lwc.MessageParser;
import com.griefcraft.util.Colors;
import com.griefcraft.util.StringUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Checks whether a newer LWC release exists.
 * <p/>
 * LWC no longer downloads (or checks for) any libraries: the SQLite and MySQL
 * drivers are bundled in the jar, so the plugin never depends on a third party
 * file host being reachable. The only network call left is the optional update
 * check against LWC's own GitHub releases, and it is fully fail-safe: any
 * problem (offline server, blocked DNS, rate limit) is logged once and the
 * plugin carries on.
 */
public class Updater {

    /**
     * Release feed: the repository the plugin is published from
     */
    public final static String REPOSITORY = "Max-Haswell/LWC";

    /**
     * Page where new releases are published
     */
    public final static String RELEASES_URL = "https://github.com/" + REPOSITORY + "/releases";

    /**
     * Where the latest release is looked up (public, no token needed)
     */
    public final static String LATEST_RELEASE_API = "https://api.github.com/repos/" + REPOSITORY + "/releases/latest";

    /**
     * Network timeout for the update check, in milliseconds
     */
    private final static int TIMEOUT = 5000;

    /**
     * If the update check has already been done in this server session.
     * <p/>
     * Volatile: the check runs on an async task (and {@code /lwc admin version}
     * runs a second one) while {@link #hasChecked()} is read on the main thread
     * by that same command. A reader that kept seeing "not checked yet" after a
     * finished check started another HTTP request - with a five second connect
     * and a five second read timeout - on every invocation.
     */
    private volatile boolean checked = false;

    /**
     * The release the last completed check saw, or null.
     * <p/>
     * Kept so that the result can be reported without asking GitHub again:
     * {@code /lwc admin debug} promises to read only what is already in memory,
     * and a five second network call inside a command would stall the server
     * tick. The check itself runs once, on an async task at startup.
     */
    private volatile Version lastKnownLatest = null;

    /**
     * @return the release the last completed check saw, or null if no check has
     *         finished or it could not reach the releases API
     */
    public Version getLastKnownLatest() {
        return lastKnownLatest;
    }

    /**
     * @return true once a check has been attempted in this session
     */
    public boolean hasChecked() {
        return checked;
    }

    /**
     * Run the update check now, on the calling thread.
     * <p/>
     * For a caller that needs an answer <b>right now</b> and is entitled to wait
     * for it - an async task, never a command on the main thread. Returns the
     * release that is published, or null when the request failed.
     *
     * @return the published release, or null
     */
    public Version fetchNow() {
        Version latest = getLatestVersion();

        lastKnownLatest = latest;
        checked = true;

        return latest;
    }

    /**
     * Start the update check asynchronously, if enabled.
     */
    public void init() {
        final LWC lwc = LWC.getInstance();

        if (!lwc.getConfiguration().getBoolean("core.updateNotifier", true)) {
            return;
        }

        lwc.getPlugin().getServer().getScheduler().scheduleAsyncDelayedTask(lwc.getPlugin(), new Runnable() {
            public void run() {
                checkForUpdate(lwc);
            }
        });
    }

    /**
     * Check for a newer release and log the result to the console.
     *
     * @param lwc
     */
    private synchronized void checkForUpdate(LWC lwc) {
        if (checked) {
            return;
        }

        Version local = LWCInfo.FULL_VERSION;

        if (local == null) {
            checked = true;
            return;
        }

        Version latest = fetchNow();

        // The console stays quiet unless there is something to act on: a server
        // without internet access and an up-to-date server both log nothing, so
        // the check never turns into startup noise. /lwc admin version still
        // reports the result on demand.
        if (latest == null) {
            return;
        }

        if (latest.newerThan(local)) {
            // The console line follows core.locale, the same setting every other
            // LWC message follows. It used to be a hardcoded English string, so
            // a server configured for Russian (core.locale: ru) still printed
            // this one line in English and looked half-translated. The language
            // keys are read here rather than through sendLocale() because the
            // update check runs on an async task before (or without) any command
            // sender, and because console messages have no colors to render.
            //
            // WARN, not INFO: this is not progress output, it is the one line
            // that tells the admin the server is running a stale build. At INFO
            // it was indistinguishable from "Flushing protection updates (3)"
            // and was the first thing lost to a level filter.
            //
            // One warning, not two: the pair was printed as two separate lines
            // ("...v4.5.99 (you are running v4.5.98)." then "Download it here:
            // ..."), which read like two unrelated messages in a busy log and
            // pushed the download link onto a line of its own. Together they are
            // one actionable sentence.
            //
            // The download part is optional: a locale (or an older language file)
            // that has no protection.update.download key must not leave a dangling
            // separator, so it is dropped instead of being appended empty.
            String download = renderUpdateNotice(lwc.getPlugin().getMessageParser(), "protection.update.download",
                    "Download it here: %url%", "url", RELEASES_URL);

            String notice = renderUpdateNotice(lwc.getPlugin().getMessageParser(), "protection.update.available",
                    "A new LWC release is available: v%latest% (you are running v%current%).",
                    "latest", latest, "current", local);

            if (download != null && !download.trim().isEmpty()) {
                notice = notice + " " + download.trim();
            }

            lwc.warn(notice);
        }
    }

    /**
     * Render one update notice in the configured locale.
     * <p/>
     * Falls back to the given English text when the locale has no such key (an
     * older or partial language file) or the parser is not available yet, so the
     * notice is never lost. Color markers are stripped because the text goes to
     * the console, where a section sign would be printed literally, and the
     * multi-line layout of a properties value is collapsed into one line.
     *
     * @param parser  the message parser, may be null
     * @param key     the locale key, e.g. "protection.update.available"
     * @param english the English text, used as the fallback
     * @param binds   key/value pairs for {@code %key%} placeholders
     * @return the text to log, never null
     */
    static String renderUpdateNotice(MessageParser parser, String key, String english, Object... binds) {
        String message = null;

        if (parser != null) {
            try {
                message = parser.parseMessage(key, binds);
            } catch (RuntimeException e) {
                // a half-loaded locale must not break the update notice
                message = null;
            }
        }

        if (message == null || message.trim().isEmpty()) {
            message = english;

            for (int index = 0; index + 1 < binds.length; index += 2) {
                if (binds[index] == null) {
                    continue;
                }

                message = StringUtil.fastReplace(message, "%" + binds[index] + "%",
                        binds[index + 1] == null ? "" : binds[index + 1].toString());
            }

            // the English fallback is a plain string; a color marker may still be
            // in it on an old locale file
            for (String marker : Colors.localeColors.keySet()) {
                message = StringUtil.fastReplace(message, marker, "");
            }
        }

        message = stripConsoleColors(message);

        // localized values are written across several properties lines
        message = message.replace("\r", " ").replace("\n", " ").replaceAll(" +", " ").trim();

        return message;
    }

    /**
     * Drop Minecraft section-sign color codes ({@code §a}) from a console line.
     *
     * @param message the text, may be null
     * @return the text with the codes removed
     */
    private static String stripConsoleColors(String message) {
        if (message == null || message.indexOf('\u00A7') < 0) {
            return message;
        }

        StringBuilder builder = new StringBuilder(message.length());

        for (int index = 0; index < message.length(); index++) {
            char current = message.charAt(index);

            if (current == '\u00A7' && index + 1 < message.length()) {
                index++;
                continue;
            }

            builder.append(current);
        }

        return builder.toString();
    }

    /**
     * Load the latest published version from the GitHub releases of this project.
     *
     * @return the latest version, or null if it could not be resolved
     */
    public Version getLatestVersion() {
        HttpURLConnection connection = null;
        InputStream inputStream = null;
        BufferedReader reader = null;

        try {
            URL url = new URL(LATEST_RELEASE_API);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(TIMEOUT);
            connection.setReadTimeout(TIMEOUT);
            connection.setRequestProperty("User-Agent", "LWC/" + LWCInfo.FULL_VERSION);
            connection.setRequestProperty("Accept", "application/vnd.github+json");

            int code = connection.getResponseCode();

            if (code != HttpURLConnection.HTTP_OK) {
                // GitHub answers 404 when there are no releases (yet); not an error for us
                return null;
            }

            inputStream = connection.getInputStream();
            reader = new BufferedReader(new InputStreamReader(inputStream, "UTF-8"));

            StringBuilder body = new StringBuilder();
            String line;

            while ((line = reader.readLine()) != null) {
                body.append(line);
            }

            String tag = parseTagName(body.toString());

            if (tag == null) {
                return null;
            }

            return new Version(tag);
        } catch (Exception e) {
            // Never let the update check break plugin startup
            return null;
        } finally {
            try {
                if (reader != null) {
                    reader.close();
                }
            } catch (IOException ignored) {
            }

            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    /**
     * Extract "tag_name" from a GitHub release JSON document.
     * <p/>
     * A tiny hand rolled parser is used on purpose: LWC must not pull in a JSON
     * library just for one field.
     *
     * @param json
     * @return the tag, e.g. "v4.5.4", or null
     */
    private static String parseTagName(String json) {
        String key = "\"tag_name\"";
        int keyIndex = json.indexOf(key);

        if (keyIndex < 0) {
            return null;
        }

        int colon = json.indexOf(':', keyIndex + key.length());
        int start = colon < 0 ? -1 : json.indexOf('"', colon + 1);

        if (start < 0) {
            return null;
        }

        int end = json.indexOf('"', start + 1);

        if (end < 0) {
            return null;
        }

        String tag = json.substring(start + 1, end).trim();

        // tags look like v4.5.4; Version only understands the numeric part
        if (tag.startsWith("v") || tag.startsWith("V")) {
            tag = tag.substring(1);
        }

        return tag.isEmpty() ? null : tag;
    }

}
