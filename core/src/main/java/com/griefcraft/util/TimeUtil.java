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

import java.util.Locale;

public class TimeUtil {

    /**
     * Parse a time string (e.g 2 hours)
     *
     * @param time
     * @return the result in seconds
     */
    public static long parseTime(String time) {
        long seconds = 0L;

        // the value comes from "/lwc admin expire <time>", i.e. from the command
        // line; split() is a regex match and a stray character in it threw out
        // of the command
        String[] split = StringUtil.splitLiteral(time, " ");

        for (int index = 0; index < split.length; index++) {
            if (index == 0) {
                continue;
            }

            String sub = split[index].toLowerCase(Locale.ROOT);
            int multiplier = 0; // e.g 2 hours = 2
            long unit = 0; // e.g hours = 3600

            try {
                multiplier = Integer.parseInt(split[index - 1]);
            } catch (NumberFormatException e) {
                continue;
            }

            // attempt to match the unit time
            if (sub.startsWith("second")) {
                unit = 1;
            } else if (sub.startsWith("minute")) {
                unit = 60;
            } else if (sub.startsWith("hour")) {
                unit = 3600;
            } else if (sub.startsWith("day")) {
                unit = 86400;
            } else if (sub.startsWith("week")) {
                unit = 604800;
            } else if (sub.startsWith("month")) {
                unit = 2629743;
            } else if (sub.startsWith("year")) {
                unit = 31556926;
            } // i do not think decade, century, millenium, etc is necessary beyond here :3

            seconds += multiplier * unit;
        }

        return seconds;
    }

    /**
     * How a duration is spelled out.
     * <p/>
     * The units and their lengths are the ones {@link #parseTime(String)} uses,
     * so "2 years" round-trips: a duration that was written as "2 years" is
     * printed back as "2 years" and not as "729 days".
     */
    private static final String[] UNIT_NAMES = {"year", "month", "day", "hour", "minute", "second"};
    private static final long[] UNIT_LENGTHS = {31556926L, 2629743L, 86400L, 3600L, 60L, 1L};

    /**
     * Convert a given time in seconds to a more readable format
     *
     * @param time a timestamp in epoch seconds
     * @return how long ago it was (e.g. "2 days 5 hours 1 minute 34 seconds"),
     * or "Not yet known" for a timestamp that is not in the past
     */
    public static String timeToString(long time) {
        long elapsed = (System.currentTimeMillis() / 1000L) - time;

        if (elapsed <= 0) {
            return "Not yet known";
        }

        return durationToString(elapsed);
    }

    /**
     * Convert a duration in seconds to a more readable format.
     * <p/>
     * This is the method for a length of time, and {@link #timeToString(long)}
     * is the method for a point in time. They are easy to mix up, and every
     * caller of the old single method did: it took an epoch timestamp but was
     * handed a duration, so the duration was divided down as if it were one -
     * two years of last-accessed time came out as "729 days", and the running
     * time in /lwc admin report as "2 days" after two days of uptime.
     *
     * @param seconds the number of seconds, negative answers "less than a second"
     * @return the time in a more readable format (e.g. "2 years 5 hours")
     */
    public static String durationToString(long seconds) {
        if (seconds < 0) {
            seconds = 0;
        }

        StringBuilder str = new StringBuilder();
        long remaining = seconds;

        for (int index = 0; index < UNIT_LENGTHS.length; index++) {
            long amount = remaining / UNIT_LENGTHS[index];

            if (amount <= 0) {
                continue;
            }

            remaining -= amount * UNIT_LENGTHS[index];

            if (str.length() > 0) {
                str.append(' ');
            }

            str.append(amount).append(' ').append(UNIT_NAMES[index]).append(amount == 1 ? "" : "s");
        }

        if (str.length() == 0) {
            return "less than a second";
        }

        return str.toString();
    }

}
