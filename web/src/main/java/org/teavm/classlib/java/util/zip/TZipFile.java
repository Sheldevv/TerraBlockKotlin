package org.teavm.classlib.java.util.zip;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;

/** Zip archives are not readable in the browser (no jar mods). */
public class TZipFile implements Closeable {
    public TZipFile(File file) {
    }

    public TZipEntry getEntry(String name) {
        return null;
    }

    @Override
    public void close() throws IOException {
    }
}
