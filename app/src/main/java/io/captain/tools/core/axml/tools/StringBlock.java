package io.captain.tools.core.axml.tools;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class StringBlock {

    private static final int CHUNK_TYPE = 1835009; // 0x001C0001
    private static final int IS_UTF8 = 256;       // 0x00000100

    private int[] m_styleOffsets;
    private int[] m_stringOffsets;
    private int[] m_styles;
    private byte[] m_strings;
    private boolean m_isUTF8;

    public int find(String string) {
        if (string == null || m_stringOffsets == null) {
            return -1;
        }
        for (int i = 0; i < m_stringOffsets.length; i++) {
            String str = getString(i);
            if (string.equals(str)) {
                return i;
            }
        }
        return -1;
    }

    public String getString(int index) {
        if (index < 0 || m_stringOffsets == null || index >= m_stringOffsets.length || m_strings == null) {
            return "";
        }
        int offset = m_stringOffsets[index];
        if (offset < 0 || offset >= m_strings.length) {
            return "";
        }

        try {
            if (m_isUTF8) {
                // UTF-8 AXML string encoding:
                // 1. Skip char count (encoded as 1 or 2 bytes)
                int[] val1 = decodeLength(m_strings, offset);
                int offset2 = offset + val1[1];

                // 2. Read byte count (encoded as 1 or 2 bytes)
                int[] val2 = decodeLength(m_strings, offset2);
                int byteLength = val2[0];
                int stringOffset = offset2 + val2[1];

                if (stringOffset < 0 || byteLength < 0 || stringOffset + byteLength > m_strings.length) {
                    return "";
                }
                return new String(m_strings, stringOffset, byteLength, StandardCharsets.UTF_8);
            } else {
                // UTF-16LE AXML string encoding:
                // 1. Read char count (2 or 4 bytes)
                int[] val = decodeLength16(m_strings, offset);
                int charCount = val[0];
                int stringOffset = offset + val[1];
                int byteLength = charCount * 2;

                if (stringOffset < 0 || byteLength < 0 || stringOffset + byteLength > m_strings.length) {
                    return "";
                }
                return new String(m_strings, stringOffset, byteLength, StandardCharsets.UTF_16LE);
            }
        } catch (Exception e) {
            return "";
        }
    }

    private static int[] decodeLength(byte[] array, int offset) {
        if (offset < 0 || offset >= array.length) {
            return new int[]{0, 0};
        }
        int len = array[offset] & 0xFF;
        if ((len & 0x80) != 0) {
            if (offset + 1 >= array.length) return new int[]{0, 1};
            return new int[]{((len & 0x7F) << 8) | (array[offset + 1] & 0xFF), 2};
        }
        return new int[]{len, 1};
    }

    private static int[] decodeLength16(byte[] array, int offset) {
        if (offset < 0 || offset + 1 >= array.length) {
            return new int[]{0, 0};
        }
        int len = (array[offset + 1] & 0xFF) << 8 | (array[offset] & 0xFF);
        if ((len & 0x8000) != 0) {
            if (offset + 3 >= array.length) return new int[]{0, 2};
            int len2 = (array[offset + 3] & 0xFF) << 8 | (array[offset + 2] & 0xFF);
            return new int[]{((len & 0x7FFF) << 16) | len2, 4};
        }
        return new int[]{len, 2};
    }

    public static StringBlock read(IntReader reader) throws IOException {
        ChunkUtil.readCheckType(reader, CHUNK_TYPE);
        int chunkSize = reader.readInt();
        int stringCount = reader.readInt();
        int styleCount = reader.readInt();
        int flags = reader.readInt();
        int stringsOffset = reader.readInt();
        int stylesOffset = reader.readInt();

        StringBlock block = new StringBlock();
        block.m_isUTF8 = (flags & IS_UTF8) != 0;
        block.m_stringOffsets = reader.readIntArray(stringCount);

        if (styleCount != 0) {
            block.m_styleOffsets = reader.readIntArray(styleCount);
        }

        int size = (stylesOffset == 0 ? chunkSize : stylesOffset) - stringsOffset;
        if (size % 4 != 0) {
            throw new IOException("String data size is not multiple of 4 (" + size + ").");
        }
        block.m_strings = reader.readByteArray(size);

        if (stylesOffset != 0) {
            int size2 = chunkSize - stylesOffset;
            if (size2 % 4 != 0) {
                throw new IOException("Style data size is not multiple of 4 (" + size2 + ").");
            }
            block.m_styles = reader.readIntArray(size2 / 4);
        }
        return block;
    }
}
