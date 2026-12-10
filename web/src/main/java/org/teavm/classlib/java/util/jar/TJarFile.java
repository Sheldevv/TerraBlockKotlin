package org.teavm.classlib.java.util.jar;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Enumeration;
import org.teavm.classlib.java.util.jar.TJarEntry;

/** No jar reading in the browser: assets come from the page. */
public class TJarFile implements Closeable {

    public TJarFile(File file) {
    }

    public Enumeration<TJarEntry> entries() {
        return Collections.emptyEnumeration();
    }

    public InputStream getInputStream(TJarEntry entry) {
        return null;
    }

    @Override
    public void close() throws IOException {
    }
}
