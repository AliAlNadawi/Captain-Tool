#ifndef ZCORE_ARSC_STRUCTS_H
#define ZCORE_ARSC_STRUCTS_H

#include <stdint.h>

/**
 * Android Resource Table Binary Format Structures.
 * Based on AOSP ResourceTypes.h
 */

#pragma pack(push, 1)

struct ResChunk_header {
    uint16_t type;
    uint16_t headerSize;
    uint32_t size;
};

enum {
    RES_NULL_TYPE               = 0x0000,
    RES_STRING_POOL_TYPE        = 0x0001,
    RES_TABLE_TYPE              = 0x0002,
    RES_XML_TYPE                = 0x0003,

    // Table types
    RES_TABLE_PACKAGE_TYPE      = 0x0200,
    RES_TABLE_TYPE_TYPE         = 0x0201,
    RES_TABLE_TYPE_SPEC_TYPE    = 0x0202,
    RES_TABLE_LIBRARY_TYPE      = 0x0203
};

struct ResTable_header {
    ResChunk_header header;
    uint32_t packageCount;
};

struct ResStringPool_header {
    ResChunk_header header;
    uint32_t stringCount;
    uint32_t styleCount;
    uint32_t flags;
    uint32_t stringsStart;
    uint32_t stylesStart;
};

enum {
    SORTED_FLAG = 1<<0,
    UTF8_FLAG = 1<<8
};

struct ResTable_package {
    ResChunk_header header;
    uint32_t id;
    uint16_t name[128]; // UTF-16
    uint32_t typeStrings;
    uint32_t lastPublicType;
    uint32_t keyStrings;
    uint32_t lastPublicKey;
    uint32_t typeIdOffset;
};

struct ResTable_typeSpec {
    ResChunk_header header;
    uint8_t id;
    uint8_t res0;
    uint16_t res1;
    uint32_t entryCount;
};

struct ResTable_type {
    ResChunk_header header;
    uint8_t id;
    uint8_t res0;
    uint16_t res1;
    uint32_t entryCount;
    uint32_t entriesStart;
    // ResTable_config follows...
};

struct ResTable_config {
    uint32_t size;
    union {
        struct {
            uint16_t mcc;
            uint16_t mnc;
        };
        uint32_t imsi;
    };
    // ... many more fields, but we only need 'size' for skipping
};

struct ResTable_entry {
    uint16_t size;
    uint16_t flags;
    uint32_t key;
};

enum {
    FLAG_COMPLEX = 0x0001,
    FLAG_PUBLIC = 0x0002
};

struct Res_value {
    uint16_t size;
    uint8_t res0;
    uint8_t dataType;
    uint32_t data;
};

#pragma pack(pop)

#endif // ZCORE_ARSC_STRUCTS_H
