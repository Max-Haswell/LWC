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

import com.griefcraft.util.Version;

public class LWCInfo {

    /**
     * Full LWC version
     */
    public static Version FULL_VERSION;

    /**
     * Sets LWC's version
     *
     * @param version
     */
    public static void setVersion(String version) {
        // getImplementationVersion() is null whenever the plugin is not loaded
        // from a jar with a manifest version (a dev server running the classes,
        // some shading setups). Concatenating it produced "4.5.59 null", and the
        // constructor of Version dereferences the string, so a null "version"
        // argument threw a NullPointerException during onEnable().
        String implementationVersion = LWCPlugin.class.getPackage().getImplementationVersion();

        if (version == null || version.trim().isEmpty()) {
            version = "0.0.0";
        }

        if (implementationVersion != null && !implementationVersion.trim().isEmpty()
                && !implementationVersion.trim().equals(version.trim())) {
            FULL_VERSION = new Version(version.trim() + " " + implementationVersion.trim());
        } else {
            FULL_VERSION = new Version(version.trim());
        }
    }

}
