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
import com.griefcraft.model.Protection;
import com.griefcraft.sql.Database;
import com.griefcraft.util.locale.ServerLanguage;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class DatabaseThread implements Runnable {

    /**
     * The LWC object
     */
    private final LWC lwc;

    /**
     * The protections waiting to be updated in the database
     */
    private final Queue<Protection> updateQueue = new ConcurrentLinkedQueue<Protection>();

    /**
     * The thread we are running in
     */
    private final Thread thread = new Thread(this);

    /**
     * If the database thread is active and running.
     * <p/>
     * Written by {@link #stop()} from the main thread and read by the loop in
     * {@link #run()}: without volatile the loop is not required to ever see the
     * change, so a stopping server could keep flushing until the JVM exits.
     */
    private volatile boolean running = false;

    /**
     * The last time the queue was flushed to the database.
     * <p/>
     * Also written by {@link #flush()} from other threads. A long is not
     * guaranteed to be written atomically on 32-bit JVMs either, so a tear here
     * would make the loop compare against a nonsense timestamp (and skip, or
     * repeat, a flush).
     */
    private volatile long lastFlush = -1L;

    /**
     * The time the next keepalive packet will be sent at
     */
    private long nextKeepalivePacket = 0;

    /**
     * Interval between pinging the database
     */
    private int pingInterval = 0;

    public DatabaseThread(LWC lwc) {
        this.lwc = lwc;
        this.running = true;
        this.lastFlush = System.currentTimeMillis();

        // read the setting *before* starting the thread: it used to start first,
        // so the first loop iteration ran with pingInterval == 0 and pinged the
        // database on every pass until the field was assigned
        pingInterval = lwc.getConfiguration().getInt("database.ping_interval", 300);

        this.thread.start();
    }

    /**
     * Adds a protection to the update queue so that it is flushed to the database asap
     *
     * @param protection
     */
    public void addProtection(Protection protection) {
        updateQueue.offer(protection);
    }

    /**
     * Removes a protection from the update queue
     *
     * @param protection
     */
    public void removeProtection(Protection protection) {
        updateQueue.remove(protection);
    }

    /**
     * Gets the current amount of protections queued to be updated
     *
     * @return the amount of protections queued to be updated
     */
    public int size() {
        return updateQueue.size();
    }

    /**
     * Stop the database thread
     */
    public void stop() {
        // stop running and interrupt the thread
        running = false;
        if (!thread.isInterrupted()) {
            thread.interrupt();
        }

        // Flush the rest of the entries
        flushDatabase();
    }

    /**
     * Recommend a flush as soon as possible. This does not guarantee the database will be flushed immediately.
     */
    public void flush() {
        lastFlush = System.currentTimeMillis() - 9999999L;
    }

    /**
     * Flush the protections to the database
     */
    private void flushDatabase() {
        if (!updateQueue.isEmpty()) {
            Database database = lwc.getPhysicalDatabase();

            // getPhysicalDatabase() answers null while the plugin is being
            // reloaded (LWC.reloadDatabase() disposes the old one and builds the
            // new one) and after a failed startup. The dereference below threw
            // an NPE out of the flush thread - into stop(), which calls this
            // method directly and therefore took the pending saves with it.
            if (database == null) {
                return;
            }

            try {
                database.setAutoCommit(false);
                database.setUseStatementCache(false);

                // Begin iterating through the queue. An entry is only dropped
                // once it has been saved: the old loop removed it up front, so a
                // failed save lost that protection's change for good instead of
                // retrying it on the next flush.
                for (Protection protection : updateQueue) {
                    protection.saveNow();
                    updateQueue.remove(protection);
                }
            } catch (RuntimeException e) {
                // saveNow() reaches the database, and a database error is
                // reported by throwing ModuleException. Without this the
                // exception escaped into the thread body, where nothing catches
                // it: the whole flush thread died, and from then on every save
                // stayed in the queue forever - locks, passwords and owner
                // changes silently stopped being written to the database until
                // the server was restarted.
                logException(e);
            } finally {
                // Commit the changes to the database - and do it even if a
                // single save failed, otherwise the connection stayed in manual
                // commit mode for every other user of it
                try {
                    database.setUseStatementCache(true);
                    database.setAutoCommit(true);
                } catch (RuntimeException e) {
                    logException(e);
                }
            }
        }

        // update the time we last flushed at
        lastFlush = System.currentTimeMillis();

    }

    /**
     * Ping the database when the keepalive interval has passed.
     * <p/>
     * This used to live in {@link #flushDatabase()}, which only runs when the
     * queue is non-empty; the loop calls it every second instead, so a lost
     * connection is noticed even when nothing is being written.
     */
    private void pingIfNecessary() {
        if (System.currentTimeMillis() <= nextKeepalivePacket) {
            return;
        }

        nextKeepalivePacket = System.currentTimeMillis() + (pingInterval * 1000);

        if (lwc.getPhysicalDatabase() != null && lwc.getPhysicalDatabase().isConnected()) {
            lwc.getPhysicalDatabase().pingDatabase();
            return;
        }

        // Not connected at all: this is the state left behind by a failed
        // reconnect (a database that was down for a moment, a restart of the
        // MySQL server). The old code only pinged while isConnected() was true,
        // so it never tried again - LWC stayed without a database until the
        // whole server was restarted.
        //
        // Only after the database has been started, though: this thread is
        // created right before LWC.load() connects, and "connected" is false for
        // that whole window. Reconnecting then built a SECOND PhysDB (with
        // autoCommit, prepare() and load() running on it) while the real one was
        // still being connected on the main thread.
        if (lwc.getPhysicalDatabase() != null && lwc.getPhysicalDatabase().isStarted()) {
            lwc.getPhysicalDatabase().reconnect();
        }
    }

    /**
     * Report an error without letting it kill the flush thread.
     *
     * @param e the error
     */
    private void logException(RuntimeException e) {
        Throwable cause = e.getCause() != null ? e.getCause() : e;
        lwc.log(ServerLanguage.message("database.flush.failed", cause.getMessage()));

        if (!(cause instanceof java.sql.SQLException)) {
            // not a plain database error: keep the trace, it is a real bug
            e.printStackTrace();
        }
    }

    public void run() {
        while (running) {
            // how many seconds between each flush
            int interval = lwc.getConfiguration().getInt("core.flushInterval", 5);

            if (interval > 120) {
                interval = 120;
            }

            long currentTime = System.currentTimeMillis();
            long intervalMilliseconds = interval * 1000L;

            // compare the current time to the last flush
            if (currentTime - lastFlush > intervalMilliseconds) {
                try {
                    flushDatabase();
                } catch (RuntimeException e) {
                    // nothing may leave this loop: an uncaught exception ends
                    // the thread and the queue is never written again
                    logException(e);
                }
            }

            try {
                // the keepalive is part of flushDatabase(), so an unreachable
                // database must not be able to end the thread either
                pingIfNecessary();
            } catch (RuntimeException e) {
                logException(e);
            }

            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                running = false;
                // keep the interrupt flag: stop() interrupts the thread and
                // expects it to end, and swallowing the exception resets it
                Thread.currentThread().interrupt();
            }
        }
    }

}
