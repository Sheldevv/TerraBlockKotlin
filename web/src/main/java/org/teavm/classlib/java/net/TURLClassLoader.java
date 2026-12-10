package org.teavm.classlib.java.net;

/** No class loading from jars in the browser: mods are not supported. */
public class TURLClassLoader extends ClassLoader {
    public TURLClassLoader(TURL[] urls, ClassLoader parent) {
        super(parent);
    }

    public void close() throws java.io.IOException {
    }
}
