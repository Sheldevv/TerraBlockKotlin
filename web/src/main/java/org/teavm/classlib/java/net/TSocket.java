package org.teavm.classlib.java.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Browsers cannot open raw TCP sockets, so connecting always fails with a clear
 * message. NetClient turns that into "could not connect", and single player is
 * unaffected.
 */
public class TSocket {

    private boolean closed;

    public TSocket() {
    }

    public void connect(TSocketAddress address, int timeout) throws IOException {
        throw new IOException("Multiplayer needs TCP, which the browser cannot open");
    }

    public void connect(TSocketAddress address) throws IOException {
        connect(address, 0);
    }

    public void setSoTimeout(int millis) {
    }

    public void setTcpNoDelay(boolean value) {
    }

    public InputStream getInputStream() throws IOException {
        throw new IOException("not connected");
    }

    public OutputStream getOutputStream() throws IOException {
        throw new IOException("not connected");
    }

    public boolean isConnected() {
        return false;
    }

    public boolean isClosed() {
        return closed;
    }

    public void close() {
        closed = true;
    }
}
