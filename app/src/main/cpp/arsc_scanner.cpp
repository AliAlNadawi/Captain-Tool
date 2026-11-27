#include "arsc_scanner.h"
#include <sys/mman.h>
#include <sys/stat.h>
#include <fcntl.h>
#include <unistd.h>
#include <android/log.h>
#include <codecvt>
#include <locale>

#define LOG_TAG "ArscScanner"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

ArscScanner::ArscScanner() : fd(-1), mappedData(MAP_FAILED), fileSize(0), stringPoolOffset(0), isUtf8(false) {}

ArscScanner::~ArscScanner() {
    close();
}

bool ArscScanner::open(const char* path) {
    fd = ::open(path, O_RDONLY);
    if (fd < 0) return false;
    return openFd(fd);
}

bool ArscScanner::openFd(int fileDescriptor) {
    struct stat st;
    if (fstat(fileDescriptor, &st) < 0) return false;
    fileSize = st.st_size;

    mappedData = mmap(nullptr, fileSize, PROT_READ, MAP_SHARED, fileDescriptor, 0);
    if (mappedData == MAP_FAILED) {
        ::close(fileDescriptor);
        return false;
    }
    return true;
}

void ArscScanner::close() {
    if (mappedData != MAP_FAILED) {
        munmap(mappedData, fileSize);
        mappedData = MAP_FAILED;
    }
    if (fd >= 0) {
        ::close(fd);
        fd = -1;
    }
}

bool ArscScanner::validateChunk(uint32_t offset, uint16_t expectedType) {
    if (offset + sizeof(ResChunk_header) > fileSize) return false;
    ResChunk_header* header = (ResChunk_header*)((uint8_t*)mappedData + offset);
    if (header->type != expectedType) return false;
    if (offset + header->size > fileSize) return false;
    return true;
}

bool ArscScanner::scan() {
    if (mappedData == MAP_FAILED) return false;

    uint32_t offset = 0;
    if (!validateChunk(offset, RES_TABLE_TYPE)) return false;

    ResTable_header* tableHeader = (ResTable_header*)mappedData;
    offset += tableHeader->header.headerSize;

    while (offset < fileSize) {
        ResChunk_header* chunk = (ResChunk_header*)((uint8_t*)mappedData + offset);
        if (offset + chunk->size > fileSize) break;

        if (chunk->type == RES_STRING_POOL_TYPE) {
            stringPoolOffset = offset;
            ResStringPool_header* pool = (ResStringPool_header*)chunk;
            isUtf8 = (pool->flags & UTF8_FLAG) != 0;
        } else if (chunk->type == RES_TABLE_PACKAGE_TYPE) {
            ResTable_package* pkg = (ResTable_package*)chunk;
            PackageIndex pIdx;
            pIdx.id = pkg->id;
            pIdx.offset = offset;

            // UTF-16 name to u16string
            pIdx.name = std::u16string((const char16_t*)pkg->name);

            // Scan types within package
            uint32_t pkgOffset = offset + pkg->header.headerSize;
            uint32_t pkgEnd = offset + pkg->header.size;

            while (pkgOffset < pkgEnd) {
                ResChunk_header* pkgChunk = (ResChunk_header*)((uint8_t*)mappedData + pkgOffset);
                if (pkgChunk->type == RES_TABLE_TYPE_SPEC_TYPE) {
                    ResTable_typeSpec* spec = (ResTable_typeSpec*)pkgChunk;
                    TypeIndex tIdx;
                    tIdx.id = spec->id;
                    tIdx.offset = pkgOffset;
                    tIdx.entryCount = spec->entryCount;
                    pIdx.types.push_back(tIdx);
                }
                pkgOffset += pkgChunk->size;
            }
            packages.push_back(pIdx);
        }

        offset += chunk->size;
        if (chunk->size == 0) break; // Prevent infinite loop on corrupt files
    }

    return !packages.empty();
}

std::string ArscScanner::getString(uint32_t index) {
    return getStringFromPool(stringPoolOffset, index);
}

std::string ArscScanner::getStringFromPool(uint32_t poolOffset, uint32_t index) {
    if (poolOffset == 0 || mappedData == MAP_FAILED) return "";

    ResStringPool_header* pool = (ResStringPool_header*)((uint8_t*)mappedData + poolOffset);
    if (index >= pool->stringCount) return "";

    uint32_t* indices = (uint32_t*)((uint8_t*)pool + pool->header.headerSize);
    uint8_t* stringsBase = (uint8_t*)pool + pool->stringsStart;
    uint8_t* strPtr = stringsBase + indices[index];

    bool poolIsUtf8 = (pool->flags & UTF8_FLAG) != 0;

    if (poolIsUtf8) {
        uint16_t u8len = *strPtr;
        if (u8len & 0x80) {
            u8len = ((u8len & 0x7F) << 8) | *(strPtr + 1);
            strPtr += 2;
        } else {
            strPtr += 1;
        }
        if (*strPtr & 0x80) strPtr += 2; else strPtr += 1;
        return {(const char*)strPtr, u8len};
    } else {
        uint16_t u16len = *(uint16_t*)strPtr;
        if (u16len & 0x8000) {
            u16len = ((u16len & 0x7FFF) << 16) | *(uint16_t*)(strPtr + 2);
            strPtr += 4;
        } else {
            strPtr += 2;
        }
        return utf16ToUtf8((const uint16_t*)strPtr, u16len);
    }
}

std::string ArscScanner::getResourceKey(uint32_t resId) {
    if (mappedData == MAP_FAILED) return "";
    uint32_t packageId = (resId >> 24) & 0xFF;
    uint32_t typeId = (resId >> 16) & 0xFF;
    uint32_t entryId = resId & 0xFFFF;
    if (packageId == 0) packageId = 0x7F;

    for (const auto& pkg : packages) {
        if (pkg.id == packageId) {
            ResTable_package* resPkg = (ResTable_package*)((uint8_t*)mappedData + pkg.offset);
            uint32_t keyPoolOffset = pkg.offset + resPkg->keyStrings;
            uint32_t pkgEnd = pkg.offset + resPkg->header.size;
            uint32_t pkgOffset = pkg.offset + resPkg->header.headerSize;

            while (pkgOffset < pkgEnd) {
                ResChunk_header* chunk = (ResChunk_header*)((uint8_t*)mappedData + pkgOffset);
                if (chunk->type == RES_TABLE_TYPE_TYPE) {
                    ResTable_type* type = (ResTable_type*)chunk;
                    if (type->id == typeId && entryId < type->entryCount) {
                        uint32_t* offsets = (uint32_t*)((uint8_t*)type + type->header.headerSize);
                        uint32_t entryOffset = offsets[entryId];
                        if (entryOffset != 0xFFFFFFFF) {
                            ResTable_entry* entry = (ResTable_entry*)((uint8_t*)type + type->entriesStart + entryOffset);
                            return getStringFromPool(keyPoolOffset, entry->key);
                        }
                    }
                }
                pkgOffset += chunk->size;
                if (chunk->size == 0) break;
            }
        }
    }
    return "";
}

std::string ArscScanner::resolveResId(uint32_t resId) {
    if (mappedData == MAP_FAILED) return "";
    uint32_t packageId = (resId >> 24) & 0xFF;
    uint32_t typeId = (resId >> 16) & 0xFF;
    uint32_t entryId = resId & 0xFFFF;
    if (packageId == 0) packageId = 0x7F;

    for (const auto& pkg : packages) {
        if (pkg.id == packageId) {
            uint32_t pkgEnd = pkg.offset + ((ResChunk_header*)((uint8_t*)mappedData + pkg.offset))->size;
            uint32_t pkgOffset = pkg.offset + ((ResChunk_header*)((uint8_t*)mappedData + pkg.offset))->headerSize;
            while (pkgOffset < pkgEnd) {
                ResChunk_header* chunk = (ResChunk_header*)((uint8_t*)mappedData + pkgOffset);
                if (chunk->type == RES_TABLE_TYPE_TYPE) {
                    ResTable_type* type = (ResTable_type*)chunk;
                    if (type->id == typeId && entryId < type->entryCount) {
                        uint32_t* offsets = (uint32_t*)((uint8_t*)type + type->header.headerSize);
                        uint32_t entryOffset = offsets[entryId];
                        if (entryOffset != 0xFFFFFFFF) {
                            ResTable_entry* entry = (ResTable_entry*)((uint8_t*)type + type->entriesStart + entryOffset);
                            if (!(entry->flags & FLAG_COMPLEX)) {
                                Res_value* value = (Res_value*)((uint8_t*)entry + entry->size);
                                if (value->dataType == 0x03) return getString(value->data);
                                else if (value->dataType == 0x01) return resolveResId(value->data);
                            }
                        }
                    }
                }
                pkgOffset += chunk->size;
                if (chunk->size == 0) break;
            }
        }
    }
    return "";
}

std::string ArscScanner::utf16ToUtf8(const uint16_t* src, size_t len) {
    std::wstring_convert<std::codecvt_utf8_utf16<char16_t>, char16_t> convert;
    try {
        return convert.to_bytes((const char16_t*)src, (const char16_t*)src + len);
    } catch (...) {
        return "Encoding Error";
    }
}

std::vector<std::string> ArscScanner::getEntriesBatch(uint32_t pkgIdx, uint32_t typeIdx, uint32_t start, uint32_t count) {
    return {};
}

std::vector<std::pair<uint32_t, std::string>> ArscScanner::searchStrings(const std::string& query, bool matchCase) {
    std::vector<std::pair<uint32_t, std::string>> results;
    if (stringPoolOffset == 0) return results;
    ResStringPool_header* pool = (ResStringPool_header*)((uint8_t*)mappedData + stringPoolOffset);
    uint32_t* indices = (uint32_t*)((uint8_t*)pool + pool->header.headerSize);
    uint8_t* stringsBase = (uint8_t*)pool + pool->stringsStart;
    for (uint32_t i = 0; i < pool->stringCount; i++) {
        const char* strData = (const char*)(stringsBase + indices[i]);
        if (strstr(strData, query.c_str())) results.push_back({i, strData});
        if (results.size() > 1000) break;
    }
    return results;
}
