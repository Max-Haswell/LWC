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

package com.griefcraft.io;

import com.griefcraft.lwc.LWC;
import com.griefcraft.model.Protection;
import com.griefcraft.sql.Database;
import com.griefcraft.sql.PhysDB;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;

import java.io.File;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;

public class BackupManager {

    /**
     * The result for a backup operationMode
     */
    public enum Result {
        OK, FAILURE
    }

    /**
     * The folder where backups are stored at
     */
    /**
     * Filled in by the constructor from the plugin's own data folder, so a
     * server that renames plugins/ (or runs the plugin from a sub folder) still
     * writes backups next to its data. The literal is only a fallback for the
     * case where the manager is used before the plugin is initialised.
     */
    public static String BACKUP_FOLDER = "plugins/LWC/backups/";

    /**
     * The date format to name backup files with by default
     */
    private static String DATE_FORMAT = "MM-dd-yyyy-HHmm";

    /**
     * The file extension for compressed backups
     */
    private static String FILE_EXTENSION_COMPRESSED = ".lwc.gz";

    /**
     * The file extension of uncompressed backups
     */
    private static String FILE_EXTENSION_UNCOMPRESSED = ".lwc";

    /**
     * The amount of protection block gets to batch at once
     */
    private static int BATCH_SIZE = 250;

    /**
     * The folder backups are stored in
     */
    private File backupFolder = new File(BACKUP_FOLDER);

    /**
     * The files a background thread is writing right now.
     * <p/>
     * createBackup() returns before a single byte is on disk, so the name of a
     * backup is known (and listed, and restorable) while it is still being
     * filled in. Restoring such a file read whatever happened to have been
     * flushed so far and reported success - the rest of the protections simply
     * never came back.
     */
    private final Set<File> inProgress = Collections.synchronizedSet(new HashSet<File>());

    /**
     * Backup creation flags
     */
    public enum Flag {

        /**
         * Backup protection objects
         */
        BACKUP_PROTECTIONS,

        /**
         * Backup blocks along with their inventory contents (if applicable) also
         */
        BACKUP_BLOCKS,

        /**
         * Compress the backup using GZip
         */
        COMPRESSION

    }

    public BackupManager() {
        LWC lwc = LWC.getInstance();

        if (lwc != null && lwc.getPlugin() != null && lwc.getPlugin().getDataFolder() != null) {
            BACKUP_FOLDER = new File(lwc.getPlugin().getDataFolder(), "backups").getAbsolutePath() + File.separator;
            backupFolder = new File(BACKUP_FOLDER);
        }

        if (!backupFolder.exists()) {
            backupFolder.mkdirs();
        }
    }

    /**
     * Begin restoring a backup. This should be ran in a separate thread.
     * Any world calls are offloaded to the world thread using the scheduler. No world reads are done, only writes.
     *
     * @param name
     * @return OK if successful, otherwise FAILURE
     */
    public Result restoreBackup(String name) {
        try {
            Backup backup = loadBackup(name);

            if (backup == null) {
                return Result.FAILURE;
            }

            return restoreBackup(backup);
        } catch (IOException e) {
            System.out.println("[BackupManager] Caught: " + e.getMessage());
            return Result.FAILURE;
        } catch (RuntimeException e) {
            // loadBackup() reads no bytes, but new Backup(..) can still reject a
            // file (an archive that is not a gzip stream); that surfaced as a
            // RuntimeException out of "/lwc admin backup load"
            System.out.println("[BackupManager] Could not open the backup " + name + ": " + e);
            return Result.FAILURE;
        }
    }

    /**
     * Begin restoring a backup. This should be ran in a separate thread.
     * Any world calls are offloaded to the world thread using the scheduler. No world reads are done, only writes.
     *
     * @param backup
     * @return OK if successful, otherwise FAILURE
     */
    public Result restoreBackup(Backup backup) {
        try {
            // Read in the backup's header
            backup.readHeader();

            // A file from a newer build uses a layout this one cannot read; the
            // old code did not look at the revision at all and would decode
            // garbage, i.e. restore nonsense or nothing, with no explanation.
            if (backup.getRevision() > Backup.CURRENT_REVISION) {
                System.out.println("[BackupManager] Refusing to restore: the backup is revision " + backup.getRevision()
                        + ", this build understands up to " + Backup.CURRENT_REVISION + ". Update LWC and try again.");
                return Result.FAILURE;
            }

            // begin restoring :)
            Restorable restorable;
            int count = 0;
            int protectionCount = 0;
            int blockCount = 0;
            while ((restorable = backup.readRestorable()) != null) {
                restorable.restore();

                if (count % 2000 == 0) {
                    System.out.println("[Backup] Restored restorables: " + count);
                }
                count ++;

                // TODO THIS IS HACKS :-( ALSO ENUM ENUM
                if (restorable.getType() == 0) {
                    protectionCount ++;
                } else if (restorable.getType() == 1) {
                    blockCount ++;
                }
            }

            System.out.println(String.format("[BackupManager] Restored %d restorables. %d were protections, %d blocks.", count, protectionCount, blockCount));

            // A restore writes rows straight through registerProtection(), not
            // through the events the limits module listens to, and it can bring
            // back thousands of them. Rebuild the cache the same way the bulk
            // delete commands do.
            // the restore runs in an async task and the handle can be disposed
            // in the meantime; the rows are already written, so this only skips
            // the cache rebuild instead of failing the whole restore
            if (LWC.getInstance().getPhysicalDatabase() != null) {
                LWC.getInstance().getPhysicalDatabase().precache();
            }

            return Result.OK;
        } catch (IOException e) {
            System.out.println("[BackupManager] Caught: " + e.getMessage());
            return Result.FAILURE;
        } catch (RuntimeException e) {
            // readRestorable() reports an unknown record type with an
            // UnsupportedOperationException, and a truncated frame can surface as
            // any number of runtime exceptions (a huge data length, an ItemStack
            // the constructor rejects, a UTF field that no longer matches). Only
            // IOException was caught, so a damaged backup file threw out of the
            // command and left the "in progress" bookkeeping to the finally
            // below only by luck. A restore that cannot finish is a failure.
            System.out.println("[BackupManager] Could not restore the backup: " + e);
            return Result.FAILURE;
        } finally {
            // the file handle used to stay open for the rest of the server's life
            // every time a backup was restored
            try {
                backup.close();
            } catch (IOException e) {
                System.out.println("[BackupManager] Could not close the backup: " + e.getMessage());
            }
        }
    }

    /**
     * Find a name that is not taken yet.
     *
     * @param name      the base name
     * @param extension the file extension, including the dot
     * @return a file in the backup folder that does not exist
     */
    static File nextFreeFile(File folder, String name, String extension) {
        File file = new File(folder, name + extension);

        // -1, -2, ... up to a sane limit: never loop forever on a folder the
        // plugin cannot see (a file that always looks absent)
        for (int suffix = 1; file.exists() && suffix < 1000; suffix++) {
            file = new File(folder, name + "-" + suffix + extension);
        }

        return file;
    }

    /**
     * @param file the backup file
     * @return true while a background thread is still writing it
     */
    private boolean isBeingWritten(File file) {
        return file != null && inProgress.contains(file.getAbsoluteFile());
    }

    /**
     * Remove a backup file whose creation failed.
     *
     * @param file the file to remove
     */
    private static void deletePartialBackup(File file) {
        if (file != null && file.exists() && !file.delete()) {
            System.out.println("[Backup] Could not remove the incomplete backup " + file.getName());
        }
    }

    /**
     * Load a backup
     *
     * @param name
     * @return
     */
    public Backup loadBackup(String name) throws IOException {
        File file;

        // Try to load the compressed version
        file = new File(BACKUP_FOLDER, name + FILE_EXTENSION_COMPRESSED);

        if (file.exists()) {
            if (isBeingWritten(file)) {
                System.out.println("[BackupManager] The backup " + file.getName() + " is still being written, refusing to restore it.");
                return null;
            }

            // Bingo
            return new Backup(file, Backup.OperationMode.READ, EnumSet.of(Flag.COMPRESSION));
        }

        // Try uncompressed
        file = new File(BACKUP_FOLDER, name + FILE_EXTENSION_UNCOMPRESSED);

        if (file.exists()) {
            if (isBeingWritten(file)) {
                System.out.println("[BackupManager] The backup " + file.getName() + " is still being written, refusing to restore it.");
                return null;
            }

            return new Backup(file, Backup.OperationMode.READ, EnumSet.noneOf(Flag.class));
        }

        // Nothing :-(
        return null;
    }

    /**
     * Write one batch of protections (and their blocks, if requested) to a backup.
     * <p/>
     * The world is only read on the main thread, so the blocks are loaded first
     * with a single synchronous call and then written from this thread.
     *
     * @param backup       the backup to write to
     * @param flags        what to write
     * @param scheduler    the server scheduler
     * @param plugin       the plugin, for the scheduler
     * @param protections  the batch to write
     * @throws Exception if the main thread could not be reached
     */
    private static void writeBatch(final Backup backup, final EnumSet<Flag> flags,
                                   final BukkitScheduler scheduler, final Plugin plugin,
                                   final List<Protection> protections) throws Exception {
        // Get all of the blocks in the world
        Future<Void> getBlocks = scheduler.callSyncMethod(plugin, new Callable<Void>() {
            public Void call() throws Exception {
                for (Protection protection : protections) {
                    protection.getBlock(); // this will cache it also :D
                }

                return null;
            }
        });

        // Get all of the blocks
        getBlocks.get();

        for (Protection protection : protections) {
            try {
                // if we are writing the block to the backup, do that before we write the protection
                // (an entity protection has no block - its x/y/z only say where the
                // frame stood, so writing the block there backs up an unrelated chest)
                if (flags.contains(Flag.BACKUP_BLOCKS) && !protection.isEntityProtection()) {
                    // now we can get the block from the world. It answers null for a
                    // protection in an unloaded (or removed) world: RestorableBlock
                    // then threw an NPE, which the catch below turned into "skip
                    // this protection" - the protection row itself was dropped from
                    // the backup as well, so a restore could not put it back.
                    Block block = protection.getBlock();

                    if (block == null) {
                        // write the protection row alone, the block cannot be read
                        if (flags.contains(Flag.BACKUP_PROTECTIONS)) {
                            writeProtection(backup, protection);
                        }

                        continue;
                    }

                    // Wrap the block object in a RestorableBlock object
                    RestorableBlock rblock = RestorableBlock.wrapBlock(block);

                    // Write it
                    if (rblock != null) {
                        backup.writeRestorable(rblock);
                    }
                }

                // Now write the protection after the block if we are writing protections
                if (flags.contains(Flag.BACKUP_PROTECTIONS)) {
                    writeProtection(backup, protection);
                }
            } catch (Exception e) {
                System.out.println("Caught: " + e.getMessage() + ". Carrying on...");
            }
        }
    }

    /**
     * Write one protection row into the backup.
     * <p/>
     * {@code wrapProtection()} answers null for a protection whose date cannot
     * be read (it reports the reason and returns null), and the row was then
     * handed straight to {@code writeRestorable()}: the {@code getType()} on the
     * null threw into the per-protection catch, which logs the message only -
     * so the protection was silently missing from a backup that reported
     * success.
     *
     * @param backup     the backup to write to
     * @param protection the protection to write
     * @throws IOException if the row could not be written
     */
    private static void writeProtection(Backup backup, Protection protection) throws IOException {
        RestorableProtection restorable = RestorableProtection.wrapProtection(protection);

        if (restorable == null) {
            System.out.println("[Backup] Could not encode the protection " + protection
                    + ", it is missing from this backup (the reason is logged above)");
            return;
        }

        backup.writeRestorable(restorable);
    }

    /**
     * Create a backup of the given objects.
     * When this returns, it is not guaranteed that the backup is fully written to the disk.
     *
     * @param name
     * @param flags
     * @return
     */
    public Backup createBackup(String name, final EnumSet<Flag> flags) {
        final LWC lwc = LWC.getInstance();
        final Plugin plugin = lwc.getPlugin();
        Server server = Bukkit.getServer();
        final BukkitScheduler scheduler = server.getScheduler();
        String extension = flags.contains(Flag.COMPRESSION) ? FILE_EXTENSION_COMPRESSED : FILE_EXTENSION_UNCOMPRESSED;
        // The default name only has minute resolution, so two backups within the
        // same minute (two "/lwc admin backup create" in a row, or a scheduled
        // one racing an admin's) landed on the same path. The second
        // FileOutputStream truncated the file the first thread was still
        // writing, and both threads then appended to one file: an unreadable
        // backup, plus the first backup destroyed.
        final File backupFile = nextFreeFile(backupFolder, name, extension);

        // Our backup file
        try {
            final Backup backup = new Backup(backupFile, Backup.OperationMode.WRITE, flags);

            inProgress.add(backupFile.getAbsoluteFile());

            scheduler.scheduleAsyncDelayedTask(plugin, new Runnable() {
                public void run() {
                    // its own connection for the streaming read. It used to be
                    // left open: every /lwc admin backup created one, and a server
                    // that backs up on a schedule ran out of MySQL connections.
                    PhysDB database = null;
                    Statement resultStatement = null;
                    ResultSet result = null;

                    try {
                        System.out.println("Processing backup request now in a separate thread");

                        // The main database handle can be gone by now: the task is
                        // queued, and "/lwc admin reload database" or a disable
                        // disposes it in the meantime. It is only read for the row
                        // count and the engine type, both of which the backup's own
                        // connection answers just as well.
                        if (lwc.getPhysicalDatabase() == null) {
                            System.out.println("[Backup] LWC is no longer connected to a database, aborting the backup");
                            throw new IllegalStateException("database unavailable");
                        }

                        // the list of protections work off of. We batch updates to the world
                        // so we can more than 20 results/second.
                        final List<Protection> protections = new ArrayList<Protection>(BATCH_SIZE);

                        // amount of protections
                        int totalProtections = lwc.getPhysicalDatabase().getProtectionCount();

                        // Write the header
                        backup.writeHeader();

                        // TODO separate stream logic to somewhere else :)
                        // Create a new database connection, we are just reading
                        database = new PhysDB();

                        // connect() answers "did not work" and leaves the
                        // connection null; the createStatement() below then threw
                        // an NPE that the catch reported as "Backup exception
                        // caught: null", which said nothing about the real
                        // problem (the MySQL server refusing a second connection
                        // is the usual one).
                        if (!database.connect()) {
                            System.out.println("[Backup] Could not open a second database connection for the backup, aborting");
                            throw new IllegalStateException("database connection failed");
                        }

                        database.load();

                        // TODO separate stream logic to somewhere else :)
                        resultStatement = database.getConnection().createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);

                        if (lwc.getPhysicalDatabase().getType() == Database.Type.MySQL) {
                            resultStatement.setFetchSize(Integer.MIN_VALUE);
                        }

                        String prefix = lwc.getPhysicalDatabase().getPrefix();
                        result = resultStatement.executeQuery("SELECT id, owner, type, x, y, z, data, blockId, world, password, date, last_accessed, entity FROM " + prefix + "protections");
                        int count = 0;

                        while (result.next()) {
                            final Protection tprotection = database.resolveProtection(result);

                            if (count % 2000 == 0) {
                                System.out.println("[Backup] Parsed protections: " + count + "/" + totalProtections);
                            }
                            count ++;

                            // an unreadable row must not cost the whole backup
                            if (tprotection == null) {
                                continue;
                            }

                            protections.add(tprotection);

                            // wait until we have BATCH_SIZE protections
                            if (protections.size() < BATCH_SIZE) {
                                continue;
                            }

                            writeBatch(backup, flags, scheduler, plugin, protections);

                            // Clear the protection set, we are done with them
                            protections.clear();
                        }

                        // The leftovers of the last, incomplete batch were never
                        // written: with fewer than BATCH_SIZE protections in the
                        // database (i.e. almost always) the old condition compared
                        // the batch to the *total* count and simply dropped them,
                        // producing an empty backup file.
                        if (!protections.isEmpty()) {
                            writeBatch(backup, flags, scheduler, plugin, protections);
                            protections.clear();
                        }

                        // close the sql statements
                        result.close();
                        resultStatement.close();

                        // close the backup file
                        backup.close();

                        System.out.println("Backup completed!");
                    } catch (Exception e) { // database.connect() throws Exception
                        System.out.println("Backup exception caught: " + e.getMessage());

                        // The file holds a header and possibly part of the data.
                        // Leaving it there means the next automatic backup with
                        // the same name picks the same path and a "successful"
                        // restore of it silently restores a truncated set.
                        deletePartialBackup(backupFile);
                    } finally {
                        // Only closed on the happy path before: a query that blew
                        // up mid-stream left both open until dispose() collected
                        // them, which some drivers do not do at all.
                        if (result != null) {
                            try {
                                result.close();
                            } catch (SQLException e) {
                                System.out.println("[Backup] Could not close the result set: " + e.getMessage());
                            }
                        }

                        if (resultStatement != null) {
                            try {
                                resultStatement.close();
                            } catch (SQLException e) {
                                System.out.println("[Backup] Could not close the statement: " + e.getMessage());
                            }
                        }

                        // a failure halfway through used to leave the file open,
                        // and on Windows that also blocks deleting or replacing it
                        try {
                            backup.close();
                        } catch (IOException e) {
                            System.out.println("[Backup] Could not close the backup: " + e.getMessage());
                        }

                        if (database != null) {
                            database.dispose();
                        }

                        inProgress.remove(backupFile.getAbsoluteFile());
                    }
                }
            });

            return backup;
        } catch (IOException e) {
            e.printStackTrace();

            // the backup could not even be opened: nothing will finish it, so
            // dropping the marker here is what keeps the file from looking
            // "in progress" forever
            inProgress.remove(backupFile.getAbsoluteFile());
        }

        return null;
    }

    /**
     * Create a backup of all protections, blocks, and their contents
     * When this returns, it is not guaranteed that the backup is fully written to the disk.
     *
     * @param flags
     * @return
     */
    public Backup createBackup(EnumSet<Flag> flags) {
        return createBackup(new SimpleDateFormat(DATE_FORMAT).format(new Date()), flags);
    }

    /**
     * Create a backup of all protections, blocks, and their contents
     * When this returns, it is not guaranteed that the backup is fully written to the disk.
     *
     * @return
     */
    public Backup createBackup() {
        return createBackup(EnumSet.of(Flag.COMPRESSION, Flag.BACKUP_BLOCKS, Flag.BACKUP_PROTECTIONS));
    }

}
