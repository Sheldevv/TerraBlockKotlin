package org.teavm.classlib.java.nio.file.attribute;

/** File attributes are ignored by the in-memory file system. */
public interface TFileAttribute<T> {
    String name();

    T value();
}
