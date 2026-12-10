package org.teavm.classlib.java.util;

import java.util.Collections;
import java.util.Iterator;

/** TServiceLoader that finds nothing (no jar mods in the browser). */
public class TServiceLoader<S> implements Iterable<S> {

    public static <S> TServiceLoader<S> load(Class<S> service, ClassLoader loader) {
        return new TServiceLoader<>();
    }

    public static <S> TServiceLoader<S> load(Class<S> service) {
        return new TServiceLoader<>();
    }

    @Override
    public Iterator<S> iterator() {
        return Collections.emptyIterator();
    }

    public void reload() {
    }
}
