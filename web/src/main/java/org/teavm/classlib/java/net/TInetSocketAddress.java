package org.teavm.classlib.java.net;

/** Address holder; the browser build never actually connects. */
public class TInetSocketAddress extends TSocketAddress {
    private final String host;
    private final int port;

    public TInetSocketAddress(String host, int port) {
        this.host = host;
        this.port = port;
    }

    public String getHostString() {
        return host;
    }

    public int getPort() {
        return port;
    }

    @Override
    public String toString() {
        return host + ":" + port;
    }
}
