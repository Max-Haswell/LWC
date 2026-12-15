/*
 * Copyright evilmidget38. Obtained from: https://gist.github.com/evilmidget38/26d70114b834f71fb3b4
 * I (Hidendra) have made minor changes (mainly removing unused code)
 */

package com.griefcraft.util;

import com.google.common.collect.ImmutableList;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

public class UUIDFetcher implements Callable<Map<String, UUID>> {
    /**
     * Up to this long for the TCP handshake, and the same for every read.
     * <p/>
     * There was no timeout at all: the URLConnection default is "wait forever".
     * getUUID() runs on the main thread (it is reached from an access check, from
     * /lwc admin find and from the name -> UUID pass during startup), so a
     * Mojang endpoint that accepted the connection and then stopped answering
     * froze the whole server, not just the lookup.
     */
    private static final int TIMEOUT = 5000;

    private static final double PROFILES_PER_REQUEST = 100;
    private static final String PROFILE_URL = "https://api.mojang.com/profiles/minecraft";
    private final JSONParser jsonParser = new JSONParser();
    private final List<String> names;
    private final boolean rateLimiting;

    public UUIDFetcher(List<String> names, boolean rateLimiting) {
        this.names = ImmutableList.copyOf(names);
        this.rateLimiting = rateLimiting;
    }

    public UUIDFetcher(List<String> names) {
        this(names, true);
    }

    public Map<String, UUID> call() throws Exception {
        Map<String, UUID> uuidMap = new HashMap<String, UUID>();
        int requests = (int) Math.ceil(names.size() / PROFILES_PER_REQUEST);
        for (int i = 0; i < requests; i++) {
            HttpURLConnection connection = createConnection();
            Object parsed;

            // The response stream was never closed and the connection never
            // released, so every lookup left its socket open until GC ran.
            try {
                String body = JSONArray.toJSONString(names.subList(i * (int) PROFILES_PER_REQUEST, Math.min((i + 1) * (int) PROFILES_PER_REQUEST, names.size())));
                writeBody(connection, body);

                Reader reader = new InputStreamReader(connection.getInputStream(), "UTF-8");

                try {
                    parsed = jsonParser.parse(reader);
                } finally {
                    reader.close();
                }
            } finally {
                connection.disconnect();
            }

            JSONArray array = (JSONArray) parsed;
            for (Object profile : array) {
                JSONObject jsonProfile = (JSONObject) profile;
                String id = (String) jsonProfile.get("id");
                String name = (String) jsonProfile.get("name");
                UUID uuid = UUIDFetcher.toUUID(id);

                // a profile we cannot read is skipped, not stored as a null
                // UUID (see toUUID)
                if (uuid != null && name != null) {
                    uuidMap.put(name, uuid);
                }
            }
            if (rateLimiting && i != requests - 1) {
                Thread.sleep(100L);
            }
        }
        return uuidMap;
    }

    private static void writeBody(HttpURLConnection connection, String body) throws Exception {
        OutputStream stream = connection.getOutputStream();
        stream.write(body.getBytes());
        stream.flush();
        stream.close();
    }

    private static HttpURLConnection createConnection() throws Exception {
        URL url = new URL(PROFILE_URL);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setUseCaches(false);
        connection.setDoInput(true);
        connection.setDoOutput(true);
        connection.setConnectTimeout(TIMEOUT);
        connection.setReadTimeout(TIMEOUT);
        return connection;
    }

    private static UUID toUUID(String id) {
        // the id comes from the Mojang response: a truncated or missing one used
        // to throw StringIndexOutOfBoundsException out of the whole lookup, so
        // every name in that batch was lost
        if (id == null || id.length() < 32) {
            return null;
        }

        // an id that is not hexadecimal (or carries its own dashes, as some
        // proxies answer) used to throw IllegalArgumentException here, again
        // losing the whole batch
        if (!id.matches("[0-9a-fA-F]{32}")) {
            return null;
        }

        return UUID.fromString(id.substring(0, 8) + "-" + id.substring(8, 12) + "-" + id.substring(12, 16) + "-" + id.substring(16, 20) + "-" + id.substring(20, 32));
    }

}