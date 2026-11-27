package io.captain.tools.util.security;

public final class HexUtils {
    private static final char[] UPPER_CASE_DIGITS = {
            '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F'
    };

    private HexUtils() {}

    public static String encodeToString(byte[] data) {
        char[] result = new char[data.length * 2];
        for (int i = 0; i < data.length; i++) {
            int b = data[i] & 0xFF;
            result[i * 2] = UPPER_CASE_DIGITS[b >>> 4];
            result[i * 2 + 1] = UPPER_CASE_DIGITS[b & 0x0F];
        }
        return new String(result);
    }
}