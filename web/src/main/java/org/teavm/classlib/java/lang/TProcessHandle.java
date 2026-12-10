package org.teavm.classlib.java.lang;

import java.util.Optional;

/** There is no process to inspect in a browser. */
public interface TProcessHandle {

    Info info();

    static TProcessHandle current() {
        return new TProcessHandle() {
            @Override
            public Info info() {
                return new Info() {
                    @Override
                    public Optional<String> command() {
                        return Optional.empty();
                    }
                };
            }
        };
    }

    interface Info {
        Optional<String> command();
    }
}
