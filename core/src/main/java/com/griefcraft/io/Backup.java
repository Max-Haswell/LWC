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

import com.griefcraft.util.locale.ServerLanguage;
import org.bukkit.inventory.ItemStack;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.EnumSet;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class Backup {

    /**
     * The backup file's current revision.
     * <p/>
     * 1: the protection data was written with writeUTF(), i.e. at most 65535
     * bytes (see {@link #writeRestorable(Restorable)}).<br/>
     * 2: the data length is a full int, so a protection with a long access list
     * can be backed up at all.
     */
    public static final int CURRENT_REVISION = 2;

    /**
     * The most items one backed up block can hold.
     * <p/>
     * {@code writeRestorable()} writes the count with writeShort(), and the
     * largest inventory this build can restore into is a double chest (54
     * slots). A count above this is a damaged file, not a big chest, and the
     * reader refuses it instead of walking into the next record.
     */
    static final int MAX_ITEMS_PER_BLOCK = 4096;

    /**
     * The largest {@code data} blob a protection entry may carry: the JSON with
     * every right and flag.
     * <p/>
     * The length in the file is a full int, so a truncated or hand-edited entry
     * can name almost 2 GiB. {@code new byte[dataLength]} then tried to allocate
     * it - an OutOfMemoryError, which is an Error and escapes the restore's
     * {@code catch (IOException)} / {@code catch (RuntimeException)} - in the
     * middle of /lwc admin restore. A chest with a few thousand rights stays far
     * below this.
     */
    static final int MAX_DATA_LENGTH = 64 * 1024 * 1024;

    /**
     * The operations the backup is allowed to perform
     */
    public enum OperationMode {
        READ, WRITE
    }

    /**
     * The file this backup is located at
     */
    private final File file;

    /**
     * The operationMode we are allowed to perform
     */
    private final OperationMode operationMode;

    /**
     * The flags we are using
     */
    private final EnumSet<BackupManager.Flag> flags;

    /**
     * This backup's revision number
     */
    private int revision;

    /**
     * Whether the revision above came from the file (TRUE) or is still this
     * build's own default (FALSE).
     * <p/>
     * Every record is laid out according to the revision, and the default is
     * {@link #CURRENT_REVISION}. Reading a record before the header was read
     * therefore decoded a version 1 file with the version 2 layout - silently,
     * because the length prefix of the old {@code writeUTF()} happens to be a
     * plausible length. {@link #readRestorable()} refuses to guess instead.
     */
    private boolean headerRead = false;

    /**
     * The time the backup was created it
     */
    private long created;

    /**
     * The backup's input stream if we are reading
     */
    private DataInputStream inputStream;

    /**
     * The backup's output stream if we are writing
     */
    private DataOutputStream outputStream;

    public Backup(File file, OperationMode operationMode, EnumSet<BackupManager.Flag> flags) throws IOException {
        this.file = file;
        this.operationMode = operationMode;
        this.flags = flags;

        if (!file.exists()) {
            if (operationMode == OperationMode.READ) {
                throw new UnsupportedOperationException("The backup could not be read");
            } else {
                file.createNewFile();
            }
        }

        // Set some base data if we're writing. Reading starts without a
        // revision: readHeader() is the only place that learns it, and until
        // then the records cannot be decoded at all (see headerRead).
        if (operationMode == OperationMode.WRITE) {
            revision = CURRENT_REVISION;
            created = System.currentTimeMillis() / 1000;
        }

        // Are we using compression?
        boolean compression = flags.contains(BackupManager.Flag.COMPRESSION);

        // create the stream we need
        if (operationMode == OperationMode.READ) {
            FileInputStream fis = new FileInputStream(file);

            // A corrupt gzip header makes the constructor below throw, and the
            // plain file stream was then never closed: restoring a truncated
            // backup locked the file on Windows.
            try {
                inputStream = new DataInputStream(compression ? new GZIPInputStream(fis) : fis);
            } catch (IOException e) {
                fis.close();
                throw e;
            }
        } else if (operationMode == OperationMode.WRITE) {
            FileOutputStream fos = new FileOutputStream(file);

            try {
                outputStream = new DataOutputStream(compression ? new GZIPOutputStream(fos) : fos);
            } catch (IOException e) {
                fos.close();
                throw e;
            }
        }
    }

    /**
     * Read an entity from the backup file
     *
     * @return
     */
    protected Restorable readRestorable() throws IOException {
        if (operationMode != OperationMode.READ) {
            throw new UnsupportedOperationException("READ is not allowed on this backup.");
        }

        // The layout of every record below depends on the revision, and the
        // revision is only known after readHeader(): a caller that skipped the
        // header used to get the current revision, i.e. the wrong layout for
        // any older file, with no error to show for it.
        if (!headerRead) {
            throw new IOException("The backup header has not been read yet; call readHeader() first.");
        }

        // The object type
        int type = (byte) inputStream.read();

        // EOF
        if (type == -1) {
            return null;
        }

        // TODO enum that shit yo
        if (type == 0) { // Protection
            RestorableProtection rprotection = new RestorableProtection();
            rprotection.setId(inputStream.readInt());
            rprotection.setProtectionType(inputStream.readByte() & 0xFF);
            // block ids of blocks added by mods go above 32767, and
            // writeShort() keeps the low 16 bits, so reading them back as a
            // signed short turned 40000 into -25536: the protection was
            // restored with a block id no material exists for
            rprotection.setBlockId(inputStream.readUnsignedShort());
            rprotection.setOwner(inputStream.readUTF());
            rprotection.setWorld(inputStream.readUTF());
            rprotection.setX(inputStream.readInt());
            rprotection.setY(inputStream.readShort());
            rprotection.setZ(inputStream.readInt());
            // Revision 1 stored the data with writeUTF() (16-bit length, so a
            // protection with a long access list could not be written at all);
            // revision 2 writes an int length and the raw UTF-8 bytes. Backups
            // made by an older build must still restore, so the layout follows
            // the revision in the header instead of assuming the current one.
            if (revision <= 1) {
                rprotection.setData(inputStream.readUTF());
            } else {
                int dataLength = inputStream.readInt();

                if (dataLength < 0 || dataLength > MAX_DATA_LENGTH) {
                    throw new IOException("Corrupt backup: implausible data length " + dataLength);
                }

                byte[] dataBytes = new byte[dataLength];

                inputStream.readFully(dataBytes);
                rprotection.setData(new String(dataBytes, "UTF-8"));
            }
            rprotection.setCreated(inputStream.readLong());
            rprotection.setUpdated(inputStream.readLong());

            return rprotection;
        } else if (type == 1) { // Block
            RestorableBlock rblock = new RestorableBlock();
            rblock.setId(inputStream.readUnsignedShort());
            rblock.setWorld(inputStream.readUTF());
            rblock.setX(inputStream.readInt());
            rblock.setY(inputStream.readShort());
            rblock.setZ(inputStream.readInt());
            rblock.setData(inputStream.read() & 0xFF);
            // The count is a signed short in the file: a truncated frame or a
            // hand-edited one can hold a negative number (the loop then never
            // ran and the block was restored without a word) or a large one
            // (the loop walked past the end of the frame and read whatever the
            // next record held). Both are a damaged file, not an empty block.
            int itemCount = inputStream.readShort();

            if (itemCount < 0 || itemCount > MAX_ITEMS_PER_BLOCK) {
                throw new IOException("Corrupt backup: implausible item count " + itemCount);
            }

            for (int i = 0; i < itemCount; i++) {
                // Read in us some RestorableItems
                int slot = inputStream.readUnsignedShort();
                int itemId = inputStream.readUnsignedShort();
                int amount = inputStream.readShort();
                short damage = inputStream.readShort();

                // A truncated or hand-edited file can hold anything here, and
                // the ItemStack constructor rejects an amount of 0 (or less) and
                // a non-positive id with IllegalArgumentException. That is not an
                // IOException, so it escaped loadBackup()'s catch and aborted the
                // whole restore with a stack trace. Skipping the entry costs one
                // stack instead.
                if (itemId <= 0 || amount <= 0 || slot < 0) {
                    System.out.println(ServerLanguage.message("backup.skip.item", itemId, amount,
                            rblock.getWorld() + " " + rblock.getX() + "," + rblock.getY() + "," + rblock.getZ()));
                    continue;
                }

                try {
                    rblock.setSlot(slot, new ItemStack(itemId, amount, damage));
                } catch (RuntimeException e) {
                    System.out.println(ServerLanguage.message("backup.skip.item.reason", itemId, amount, e.getMessage()));
                }
            }

            // Woo!
            return rblock;
        }

        throw new UnsupportedOperationException("Read unknown type: " + type);
    }

    /**
     * Write an entity to the backup file
     *
     * @param restorable
     */
    protected void writeRestorable(Restorable restorable) throws IOException {
        if (operationMode != OperationMode.WRITE) {
            throw new UnsupportedOperationException("WRITE is not allowed on this backup.");
        }

        // write the id
        outputStream.write((byte) restorable.getType());

        // Write it
        if (restorable.getType() == 0) { // Protection, also TODO ENUMSSSSSSSSSSS
            RestorableProtection rprotection = (RestorableProtection) restorable;

            outputStream.writeInt(rprotection.getId());
            // the protection's own type, not the restorable's: writing getType()
            // here (always 0, the "protection" marker) made every restored
            // protection PUBLIC and silently dropped PASSWORD/PRIVATE/DONATION
            outputStream.writeByte(rprotection.getProtectionType());
            outputStream.writeShort(rprotection.getBlockId());
            outputStream.writeUTF(rprotection.getOwner());
            outputStream.writeUTF(rprotection.getWorld());
            outputStream.writeInt(rprotection.getX());
            outputStream.writeShort(rprotection.getY());
            outputStream.writeInt(rprotection.getZ());
            // writeUTF() stores an unsigned 16-bit length, and the data column
            // is the JSON with every right and flag. A protection with a long
            // access list (hundreds of UUIDs, which a large faction chest has)
            // threw "encoded string too long: N bytes" here - from inside
            // writeRestorable(), while the backup was already being written, so
            // the file was left truncated. Store the length ourselves instead:
            // the format is ours, and both sides changed together.
            byte[] dataBytes = rprotection.getData() == null ? new byte[0] : rprotection.getData().getBytes("UTF-8");

            outputStream.writeInt(dataBytes.length);
            outputStream.write(dataBytes);
            outputStream.writeLong(rprotection.getCreated());
            outputStream.writeLong(rprotection.getUpdated());
        } else if (restorable.getType() == 1) { // Block, TODO DID I SAY TO DO THE ENUM YET??
            RestorableBlock rblock = (RestorableBlock) restorable;

            outputStream.writeShort(rblock.getId());
            outputStream.writeUTF(rblock.getWorld());
            outputStream.writeInt(rblock.getX());
            outputStream.writeShort(rblock.getY());
            outputStream.writeInt(rblock.getZ());
            outputStream.write((byte) rblock.getData());
            outputStream.writeShort(rblock.getItems().size());

            // Write the items if there are any
            for (Map.Entry<Integer, ItemStack> entry : rblock.getItems().entrySet()) {
                int slot = entry.getKey();
                ItemStack stack = entry.getValue();

                outputStream.writeShort(slot);
                outputStream.writeShort(stack.getTypeId());
                outputStream.writeShort(stack.getAmount());
                outputStream.writeShort(stack.getDurability());
            }
        }

        outputStream.flush();
    }

    /**
     * @return the revision stored in the header (only meaningful after readHeader())
     */
    public int getRevision() {
        return revision;
    }

    /**
     * Read the backup's header
     *
     * @throws IOException
     */
    protected void readHeader() throws IOException {
        // readFully() instead of read(): a stream read is allowed to return
        // only part of the array, and the version/length checks in
        // BackupManager then ran against whatever happened to be there (or
        // against zeroes after a short frame), i.e. a valid backup could look
        // like a version mismatch
        revision = inputStream.readShort();
        created = inputStream.readLong();
        inputStream.readFully(new byte[10]); // reserved space
        headerRead = true;
    }

    /**
     * Write the backup's header
     *
     * @throws IOException
     */
    protected void writeHeader() throws IOException {
        outputStream.writeShort(revision);
        outputStream.writeLong(created);
        outputStream.write(new byte[10]); // reserved space
        outputStream.flush();
        headerRead = true;
    }

    /**
     * Close the backup file
     *
     * @throws IOException
     */
    protected void close() throws IOException {
        if (operationMode == OperationMode.READ) {
            inputStream.close();
        } else if (operationMode == OperationMode.WRITE) {
            outputStream.close();
        }
    }

}
