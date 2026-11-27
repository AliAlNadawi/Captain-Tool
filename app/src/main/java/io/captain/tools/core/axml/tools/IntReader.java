package io.captain.tools.core.axml.tools;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;

public final class IntReader {
    private boolean mBigEndian;
    private InputStream mIn;
    private int mPosition;

	// constructs an intReader with an inputstream and endiness
    public IntReader(InputStream in, boolean bigEndian) {
        this.mIn = in;
        this.mBigEndian = bigEndian;
    }

	//closes the underlying inputstream
    public final void close() {
        if (this.mIn != null) {
            try {
                this.mIn.close();
            } catch (IOException e) {
            }
            this.mIn = null;
        }
    }

	// gets the current position in the inputstream
    public final int getPosition() {
        return this.mPosition;
    }

	// reads a single byte from the inputstream
    public final int readByte() throws IOException {
        return readInt(1);
    }

	// reads a byte array of specified length
    public final byte[] readByteArray(int length) throws IOException {
        byte[] array = new byte[length];
        int offset = 0;
        while (length > 0) {
            int n = this.mIn.read(array, offset, length);
            if (n == -1) {
                throw new EOFException();
            }
            this.mPosition += n;
            offset += n;
            length -= n;
        }
        return array;
    }

	// reads an integer from the inputstream with specified byte count
    public final int readInt(int length) throws IOException {
        if (length < 0 || length > 4) {
            throw new IllegalArgumentException();
        }
        int result = 0;
        if (this.mBigEndian) {
            for (int i = (length - 1) * 8; i >= 0; i -= 8) {
                int n = this.mIn.read();
                if (n == -1) {
                    throw new EOFException();
                }
                this.mPosition++;
                result |= n << i;
            }
        } else {
            int length2 = length * 8;
            for (int i = 0; i != length2; i += 8) {
                int n = this.mIn.read();
                if (n == -1) {
                    throw new EOFException();
                }
                this.mPosition++;
                result |= n << i;
            }
        }
        return result;
    }

	// reads a 4-byte integer from the inputstream
    public final int readInt() throws IOException {
        return readInt(4);
    }

	// reads an array of 4-byte integers from the inputstream
    public final int[] readIntArray(int length) throws IOException {
        int[] array = new int[length];
        for (int i = 0; i < length; i++) {
            array[i] = readInt();
        }
        return array;
    }

	// skips a specified number of bytes in the inputstream
    public final void skip(int length) throws IOException {
        if (length <= 0) {
            return;
        }
        long n = this.mIn.skip(length);
        this.mPosition = (int) (this.mPosition + n);
        if (n != length) {
            throw new EOFException();
        }
    }

	// skips a 4-byte integer in the inputstream
    public final void skipInt() throws IOException {
        skip(4);
    }
}
