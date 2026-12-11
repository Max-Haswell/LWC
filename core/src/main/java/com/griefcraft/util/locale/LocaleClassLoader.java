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

package com.griefcraft.util.locale;

import java.io.File;
import java.net.MalformedURLException;
import java.net.URL;

public class LocaleClassLoader extends ClassLoader {

    @Override
    protected URL findResource(String name) {
        // resolved against the plugin's data folder, so custom locales keep
        // working when the plugins folder is renamed
        File file = new File(new File(com.griefcraft.scripting.ModuleLoader.ROOT_PATH, "locale"), name);

        // A URL built by concatenation was not escaped: every character that is
        // syntax in a URL was interpreted instead of being part of the name. A
        // folder such as "plugins/LWC #2" (or a name with "?" / "%") cut the
        // path short at that character, so the stream pointed at a file that
        // does not exist and a custom locale was silently ignored - the server
        // kept the bundled messages with nothing in the log to explain it.
        // toURI() escapes the path the way the URL then expects.
        try {
            // and only for a file that is really there: findResource() has to
            // answer null for a resource it does not have, while a URL built
            // from the path alone was handed out for a file that never existed
            return file.isFile() ? file.toURI().toURL() : super.findResource(name);
        } catch (MalformedURLException e) {
            e.printStackTrace();
        }

        return super.findResource(name);
    }

}
