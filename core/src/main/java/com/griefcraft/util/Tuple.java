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

public class Tuple<X, Y> {

    /**
     * The first value in the tuple
     */
    private final X x;

    /**
     * The second value in the tuple
     */
    private final Y y;

    public Tuple(X x, Y y) {
        this.x = x;
        this.y = y;
    }

    /**
     * Gets the first value in the tuple
     *
     * @return
     */
    public X first() {
        return x;
    }

    /**
     * Gets the second value in the tuple
     *
     * @return
     */
    public Y second() {
        return y;
    }

    @Override
    public boolean equals(Object object) {
        // identity first, then the fields with equals(), not with ==: two tuples
        // built from equal-but-distinct values (two Strings, two Integers above
        // the autobox cache range of 127) were not equal, so a Tuple used as a
        // map key could never be found again.
        if (this == object) {
            return true;
        }

        if (!(object instanceof Tuple)) {
            return false;
        }

        Tuple<?, ?> tuple = (Tuple<?, ?>) object;

        return equal(x, tuple.x) && equal(y, tuple.y);
    }

    /**
     * Null-safe equality, matching {@link #hashCode()}.
     */
    private static boolean equal(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }

    @Override
    public int hashCode() {
        // either half may be null (new Tuple<String, String>(null, "x")), and
        // dereferencing it turned an ordinary map put() into a
        // NullPointerException
        int hash = 17;
        hash = hash * 31 + (x == null ? 0 : x.hashCode());
        hash = hash * 31 + (y == null ? 0 : y.hashCode());

        return hash;
    }

}