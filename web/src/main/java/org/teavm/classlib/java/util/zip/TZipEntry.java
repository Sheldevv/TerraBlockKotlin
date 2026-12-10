package org.teavm.classlib.java.util.zip;

public class TZipEntry {
    private final String name;

    public TZipEntry(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public boolean isDirectory() {
        return name.endsWith("/");
    }
}
