package org.teavm.classlib.java.util.zip;

/** TInflater for the stored-block zlib streams {@link TDeflater} writes. */
public class TInflater {

    private byte[] input = new byte[0];
    private byte[] output;
    private int outputPos;
    private boolean needsInput;
    private boolean finished;

    public TInflater() {
    }

    public TInflater(boolean nowrap) {
    }

    public void setInput(byte[] bytes) {
        this.input = bytes == null ? new byte[0] : bytes;
        this.output = null;
        this.outputPos = 0;
        this.needsInput = false;
        this.finished = false;
    }

    public boolean finished() {
        return finished;
    }

    public boolean needsInput() {
        return needsInput;
    }

    public boolean needsDictionary() {
        return false;
    }

    public int inflate(byte[] buffer) {
        return inflate(buffer, 0, buffer.length);
    }

    public int inflate(byte[] buffer, int offset, int length) {
        if (output == null) output = parse();
        if (output == null) return 0;
        int remaining = output.length - outputPos;
        int count = Math.min(remaining, length);
        System.arraycopy(output, outputPos, buffer, offset, count);
        outputPos += count;
        if (outputPos >= output.length) finished = true;
        return count;
    }

    public void end() {
    }

    private byte[] parse() {
        if (input.length < 2) {
            needsInput = true;
            return new byte[0];
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int pos = 2;
        while (pos + 5 <= input.length) {
            int header = input[pos] & 0xff;
            pos++;
            int type = (header >> 1) & 0x03;
            if (type != 0) {
                throw new IllegalStateException("unsupported deflate block type " + type);
            }
            int len = (input[pos] & 0xff) | ((input[pos + 1] & 0xff) << 8);
            pos += 4;
            if (pos + len > input.length) len = input.length - pos;
            out.write(input, pos, len);
            pos += len;
            if ((header & 1) == 1) break;
        }
        return out.toByteArray();
    }
}
