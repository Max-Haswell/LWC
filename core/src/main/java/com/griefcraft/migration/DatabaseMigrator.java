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

package com.griefcraft.migration;

import com.griefcraft.model.History;
import com.griefcraft.model.Protection;
import com.griefcraft.sql.PhysDB;

import java.util.List;
import java.util.logging.Logger;

public class DatabaseMigrator {
    private static Logger logger = Logger.getLogger("LWCMigrator");

    /**
     * Converts the current database to the given database type
     *
     * @param fromDatabase The database to convert from
     * @param toDatabase The database to convert to - does not need to be initialized; new PhysDB(type) is fine
     * @return true if the conversion was most likely successful
     */
    public boolean migrate(PhysDB fromDatabase, PhysDB toDatabase) {
        boolean success = false;

        try {
            toDatabase.getConnection().setAutoCommit(false);

            // some prelim data
            int startProtections = toDatabase.getProtectionCount();
            int protectionCount = fromDatabase.getProtectionCount();
            int historyCount = fromDatabase.getHistoryCount();
            int expectedProtections = protectionCount + startProtections;

            // A conversion copies the ids of the source rows: saveProtection()
            // writes "REPLACE INTO protections (id, ...)", and REPLACE deletes
            // the row that is already there under the same id. Converting into a
            // target that holds protections therefore overwrote them - the
            // source row won, the target row (its owner, its rights, its flags)
            // was gone, and the log said nothing: the expected and the found
            // number of rows agree, because both databases hold one row per id.
            // Refusing leaves the operator with the data they still have.
            if (startProtections > 0) {
                logger.info("The target database already contains " + startProtections
                        + " protections, and the conversion keeps the ids of the rows it copies,"
                        + " so converting into it would overwrite them. The conversion was not"
                        + " attempted; empty the target database (or point LWC at a fresh one)"
                        + " and run it again.");
                return false;
            }

            if (protectionCount > 0) {
                List<Protection> tmp = fromDatabase.loadProtections();

                for (Protection protection : tmp) {
                    // sync it to the live database
                    protection.saveNow();
                }

                toDatabase.getConnection().commit();

                // the number to check is the one in the TARGET database: the
                // source is only read from and cannot change here, so comparing
                // against it compared a value with itself and the warning below
                // could never fire. A conversion that dropped rows therefore
                // looked perfectly successful.
                int converted = toDatabase.getProtectionCount();

                if (expectedProtections != converted) {
                    logger.info("Weird, only " + converted + " protections are in the database? Continuing...");
                }
            }

            if (historyCount > 0) {
                List<History> tmp = fromDatabase.loadHistory();

                for (History history : tmp) {
                    // make sure it's assumed it does not exist in the database
                    history.setExists(false);

                    // saveNow(), not sync(): sync() only queues the write on the
                    // database thread, so the history ended up in whatever
                    // connection was live by the time the queue was flushed -
                    // possibly not the one being migrated to, and certainly not
                    // inside the transaction below. A failed conversion used to
                    // leave the target database half filled with history rows.
                    history.saveNow();
                }

                toDatabase.getConnection().commit();
            }

            success = true;
        } catch (Exception e) {
            e.printStackTrace();

            // nothing of a half-done conversion may stay behind
            try {
                toDatabase.getConnection().rollback();
            } catch (Exception rollbackFailed) {
                // the connection may be the thing that failed
            }
        } finally {
            // the source connection is closed here, not on the happy path: it is
            // a database the caller is done with (its file is renamed right
            // after a successful conversion), and leaving it open on the error
            // path leaked one connection per failed conversion.
            if (fromDatabase != null) {
                try {
                    fromDatabase.getConnection().close();
                } catch (Exception e) {
                    // already closed, or never opened: nothing left to release
                }
            }

            // autoCommit has to go back on even when the conversion failed:
            // it is the live connection, and DatabaseThread flushes by toggling
            // it. Leaving it off here silently stopped every later write from
            // being committed.
            try {
                toDatabase.getConnection().setAutoCommit(true);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        return success;
    }

}
