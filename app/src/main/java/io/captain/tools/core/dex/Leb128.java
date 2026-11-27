package io.captain.tools.core.dex;

import java.nio.ByteBuffer;

public class Leb128 {
    public static int readUleb128(byte[] buffer, int[] offset) {
        int result = 0;
        int shift = 0;
        int cur;
        do {
            cur = buffer[offset[0]++] & 0xff;
            result |= (cur & 0x7f) << shift;
            shift += 7;
        } while ((cur & 0x80) != 0);
        return result;
    }

    public static void writeUleb128(byte[] buffer, int offset, int value) {
        while ((value & 0xffffff80) != 0) {
            buffer[offset++] = (byte) ((value & 0x7f) | 0x80);
            value >>>= 7;
        }
        buffer[offset] = (byte) (value & 0x7f);
    }

    public static int sizeOfUleb128(int value) {
        int count = 0;
        do {
            value >>>= 7;
            count++;
        } while (value != 0);
        return count;
    }
}
