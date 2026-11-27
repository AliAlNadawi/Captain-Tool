#ifndef ZCORE_ARSC_SCANNER_H
#define ZCORE_ARSC_SCANNER_H

#include <string>
#include <vector>
#include <map>
#include <mutex>
#include "arsc_structs.h"

class ArscScanner {
public:
    struct TypeIndex {
        uint8_t id;
        uint32_t offset;
        uint32_t entryCount;
        std::string name;
    };

    struct PackageIndex {
        uint32_t id;
        std::u16string name;
        uint32_t offset;
        std::vector<TypeIndex> types;
    };

    ArscScanner();
    ~ArscScanner();

    bool open(const char* path);
    bool openFd(int fd);
    void close();

    bool scan();

    const std::vector<PackageIndex>& getPackages() const { return packages; }

    // Lazy methods
    std::vector<std::string> getEntriesBatch(uint32_t pkgIdx, uint32_t typeIdx, uint32_t start, uint32_t count);

    std::vector<std::pair<uint32_t, std::string>> searchStrings(const std::string& query, bool matchCase);

    std::string getString(uint32_t index);
    std::string getResourceKey(uint32_t resId);
    std::string resolveResId(uint32_t resId);
    std::string getStringFromPool(uint32_t poolOffset, uint32_t index);

private:
    int fd;
    void* mappedData;
    size_t fileSize;

    std::vector<PackageIndex> packages;
    uint32_t stringPoolOffset;
    bool isUtf8;

    bool validateChunk(uint32_t offset, uint16_t expectedType);
    std::string utf16ToUtf8(const uint16_t* src, size_t len);
};

#endif // ZCORE_ARSC_SCANNER_H
