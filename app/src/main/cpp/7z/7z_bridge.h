#ifndef ZCORE_7Z_BRIDGE_H
#define ZCORE_7Z_BRIDGE_H

#include <string>
#include <vector>

namespace ZArchive {

    /**
     * Advanced 7z Compression logic.
     * Links with LZMA SDK for multi-threaded ultra compression.
     */
    bool Compress7z(const std::vector<std::string>& files,
                    const std::string& archivePath,
                    int level,
                    const std::string& password,
                    bool encryptHeaders);

    /**
     * Advanced 7z Decompression logic.
     */
    bool Decompress7z(const std::string& archivePath,
                      const std::string& destDir,
                      const std::string& password);

}

#endif // ZCORE_7Z_BRIDGE_H
