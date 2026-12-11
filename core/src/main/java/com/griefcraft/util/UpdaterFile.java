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

public class UpdaterFile {

    /**
     * The local url location
     */
    private String localLocation;

    /**
     * The remote url location
     */
    private String remoteLocation;

    public UpdaterFile(String location) {
        this.remoteLocation = location;
        this.localLocation = location;
    }

    public UpdaterFile(String localLocation, String remoteLocation) {
        this.localLocation = localLocation;
        this.remoteLocation = remoteLocation;
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof UpdaterFile)) {
            return false;
        }

        UpdaterFile other = (UpdaterFile) obj;

        // getLocalLocation()/getRemoteLocation() answer whatever was handed to
        // the constructor, and both constructors are called with whatever the
        // updater list held: reading them from `other` and calling equals() on
        // them makes the comparison asymmetric as well as nullable - the same
        // object compared from the other side answered differently, and a null
        // location threw out of contains()/remove().
        return equal(localLocation, other.getLocalLocation())
                && equal(remoteLocation, other.getRemoteLocation());
    }

    /**
     * Null-safe string equality.
     *
     * @param a one value, may be null
     * @param b the other value, may be null
     * @return TRUE when both are null or both are equal
     */
    private static boolean equal(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /**
     * Equal objects must answer the same hash.
     * <p/>
     * {@link #equals(Object)} compares the two locations, and this class did not
     * override hashCode() at all: two equal UpdaterFile objects fell into
     * different buckets of a HashSet/HashMap, so a file the updater had already
     * seen was offered again.
     */
    @Override
    public int hashCode() {
        int hash = 17;
        hash = hash * 31 + (localLocation == null ? 0 : localLocation.hashCode());
        hash = hash * 31 + (remoteLocation == null ? 0 : remoteLocation.hashCode());

        return hash;
    }

    /**
     * @return the local file location
     */
    public String getLocalLocation() {
        return localLocation;
    }

    /**
     * @return the remote url location
     */
    public String getRemoteLocation() {
        return remoteLocation;
    }

    /**
     * Set the local file location
     *
     * @param localLocation
     */
    public void setLocalLocation(String localLocation) {
        this.localLocation = localLocation;
    }

    /**
     * Set the remote url location
     *
     * @param remoteLocation
     */
    public void setRemoteLocation(String remoteLocation) {
        this.remoteLocation = remoteLocation;
    }

}
