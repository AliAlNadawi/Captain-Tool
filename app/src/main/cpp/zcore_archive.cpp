/**
 * zcore_archive.cpp — High-Performance Archiving Engine Core (V3)
 * Phase 2: Performance Core (zlib & ZIP Structure Management)
 * FIXED: EOCD robust search, zlib stream safety, and CD initialization.
 */

#include <jni.h>
#include <string>
#include <vector>
#include <android/log.h>
#include <zlib.h>
#include <sys/stat.h>
#include <fcntl.h>
#include <unistd.h>
#include <memory>
#include <ctime>
#include <cstring>
#include <errno.h>
#include <algorithm>

#define LOG_TAG "ZCore-Archive-Engine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

#define BUFFER_SIZE (128 * 1024) // World-Class standard: 128KB Chunking

namespace ZArchive {

#pragma pack(push, 1)
    struct ZipLocalHeader {
        uint32_t signature = 0x04034b50;
        uint16_t versionNeeded = 20;
        uint16_t flags = 0;
        uint16_t method = 8; // Deflate
        uint16_t lastModTime = 0;
        uint16_t lastModDate = 0;
        uint32_t crc32 = 0;
        uint32_t compressedSize = 0;
        uint32_t uncompressedSize = 0;
        uint16_t fileNameLength = 0;
        uint16_t extraFieldLength = 0;
    };

    struct ZipCentralDirHeader {
        uint32_t signature = 0x02014b50;
        uint16_t versionMadeBy = 20;
        uint16_t versionNeeded = 20;
        uint16_t flags = 0;
        uint16_t method = 8;
        uint16_t lastModTime = 0;
        uint16_t lastModDate = 0;
        uint32_t crc32 = 0;
        uint32_t compressedSize = 0;
        uint32_t uncompressedSize = 0;
        uint16_t fileNameLength = 0;
        uint16_t extraFieldLength = 0;
        uint16_t fileCommentLength = 0;
        uint16_t diskNumberStart = 0;
        uint16_t internalAttrs = 0;
        uint32_t externalAttrs = 0;
        uint32_t relativeOffset = 0;
    };

    struct ZipEOCD {
        uint32_t signature = 0x06054b50;
        uint16_t diskNumber = 0;
        uint16_t diskWithStartCD = 0;
        uint16_t totalEntriesOnDisk = 0;
        uint16_t totalEntries = 0;
        uint32_t sizeOfCD = 0;
        uint32_t offsetOfStartCD = 0;
        uint16_t commentLength = 0;
    };
#pragma pack(pop)

    /**
     * Helper to write raw data to file.
     */
    static bool WriteRaw(int fd, const void* data, size_t size) {
        if (size == 0) return true;
        return write(fd, data, size) == (ssize_t)size;
    }

    /**
     * WORLD-CLASS ENGINEERING: High-Speed ZIP Compression using zlib.
     */
    bool CompressZipInternal(const std::vector<std::string>& files, const std::string& archivePath) {
        LOGI("Starting Z-Core V3 ZIP Compression for %zu files.", files.size());

        int zipFd = open(archivePath.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0666);
        if (zipFd < 0) {
            LOGE("Failed to create archive: %s", strerror(errno));
            return false;
        }

        std::vector<ZipCentralDirHeader> centralDir;
        std::vector<std::string> fileNames;
        uint32_t currentOffset = 0;

        for (const auto& filePath : files) {
            int fileFd = open(filePath.c_str(), O_RDONLY);
            if (fileFd < 0) {
                LOGE("Could not open file for compression: %s", filePath.c_str());
                continue;
            }

            struct stat st;
            fstat(fileFd, &st);

            std::string fileName = filePath.substr(filePath.find_last_of("/\\") + 1);
            fileNames.push_back(fileName);

            ZipLocalHeader lfh;
            lfh.uncompressedSize = (uint32_t)st.st_size;
            lfh.fileNameLength = (uint16_t)fileName.length();
            lfh.extraFieldLength = 0;

            // Setup zlib stream
            z_stream strm;
            memset(&strm, 0, sizeof(strm));
            if (deflateInit2(&strm, Z_DEFAULT_COMPRESSION, Z_DEFLATED, -15, 8, Z_DEFAULT_STRATEGY) != Z_OK) {
                LOGE("deflateInit2 failed for %s", fileName.c_str());
                close(fileFd);
                continue;
            }

            uint32_t lfhOffset = currentOffset;
            if (!WriteRaw(zipFd, &lfh, sizeof(lfh)) || !WriteRaw(zipFd, fileName.c_str(), fileName.length())) {
                LOGE("Failed to write LFH or filename for %s", fileName.c_str());
                deflateEnd(&strm);
                close(fileFd);
                close(zipFd);
                return false;
            }
            currentOffset += sizeof(lfh) + (uint32_t)fileName.length();

            unsigned char in[BUFFER_SIZE];
            unsigned char out[BUFFER_SIZE];
            uint32_t crc = (uint32_t)crc32(0L, Z_NULL, 0);
            uint32_t compressedSize = 0;

            ssize_t bytesRead;
            int flush;
            do {
                bytesRead = read(fileFd, in, BUFFER_SIZE);
                if (bytesRead < 0) {
                    LOGE("Error reading file: %s", strerror(errno));
                    break;
                }

                strm.next_in = in;
                strm.avail_in = (uInt)bytesRead;
                crc = (uint32_t)crc32(crc, in, (uInt)bytesRead);

                flush = (bytesRead == 0) ? Z_FINISH : Z_NO_FLUSH;
                do {
                    strm.next_out = out;
                    strm.avail_out = BUFFER_SIZE;
                    int ret = deflate(&strm, flush);
                    if (ret == Z_STREAM_ERROR) break;

                    uint32_t have = BUFFER_SIZE - strm.avail_out;
                    if (!WriteRaw(zipFd, out, have)) {
                        LOGE("Failed to write compressed data.");
                        break;
                    }
                    compressedSize += have;
                } while (strm.avail_out == 0);
            } while (bytesRead > 0);

            deflateEnd(&strm);
            currentOffset += compressedSize;

            // Update LFH with actual CRC and sizes
            off_t endPos = lseek(zipFd, 0, SEEK_CUR);
            lseek(zipFd, lfhOffset + 14, SEEK_SET);
            write(zipFd, &crc, 4);
            write(zipFd, &compressedSize, 4);
            write(zipFd, &lfh.uncompressedSize, 4);
            lseek(zipFd, endPos, SEEK_SET);

            ZipCentralDirHeader cdh;
            memset(&cdh, 0, sizeof(cdh));
            cdh.signature = 0x02014b50;
            cdh.versionMadeBy = 20;
            cdh.versionNeeded = 20;
            cdh.method = 8;
            cdh.crc32 = crc;
            cdh.compressedSize = compressedSize;
            cdh.uncompressedSize = lfh.uncompressedSize;
            cdh.fileNameLength = (uint16_t)fileName.length();
            cdh.relativeOffset = lfhOffset;
            centralDir.push_back(cdh);

            close(fileFd);
        }

        uint32_t cdStartOffset = currentOffset;
        for (size_t i = 0; i < centralDir.size(); i++) {
            WriteRaw(zipFd, &centralDir[i], sizeof(ZipCentralDirHeader));
            WriteRaw(zipFd, fileNames[i].c_str(), fileNames[i].length());
            currentOffset += sizeof(ZipCentralDirHeader) + (uint32_t)fileNames[i].length();
        }

        ZipEOCD eocd;
        memset(&eocd, 0, sizeof(eocd));
        eocd.signature = 0x06054b50;
        eocd.totalEntries = (uint16_t)centralDir.size();
        eocd.totalEntriesOnDisk = (uint16_t)centralDir.size();
        eocd.sizeOfCD = currentOffset - cdStartOffset;
        eocd.offsetOfStartCD = cdStartOffset;
        WriteRaw(zipFd, &eocd, sizeof(eocd));

        close(zipFd);
        LOGI("Z-Core V3: ZIP finalized with %zu entries.", centralDir.size());
        return true;
    }

    /**
     * WORLD-CLASS ENGINEERING: Efficient ZIP extraction using zlib.
     */
    bool DecompressZipInternal(const std::string& archivePath, const std::string& destDir) {
        LOGI("Starting Z-Core V3 ZIP Decompression for %s", archivePath.c_str());

        int zipFd = open(archivePath.c_str(), O_RDONLY);
        if (zipFd < 0) {
            LOGE("Failed to open archive for decompression: %s", strerror(errno));
            return false;
        }

        struct stat st;
        if (fstat(zipFd, &st) != 0) {
            close(zipFd);
            return false;
        }

        // Robust EOCD Search (Scanning backwards from the end)
        ZipEOCD eocd;
        bool foundEocd = false;
        size_t scanSize = std::min((size_t)st.st_size, (size_t)65535 + sizeof(ZipEOCD));
        std::vector<unsigned char> scanBuf(scanSize);
        lseek(zipFd, st.st_size - scanSize, SEEK_SET);
        read(zipFd, scanBuf.data(), scanSize);

        for (int i = (int)scanSize - sizeof(ZipEOCD); i >= 0; i--) {
            if (*(uint32_t*)(&scanBuf[i]) == 0x06054b50) {
                memcpy(&eocd, &scanBuf[i], sizeof(ZipEOCD));
                foundEocd = true;
                break;
            }
        }

        if (!foundEocd) {
            LOGE("EOCD not found. Not a valid ZIP file.");
            close(zipFd);
            return false;
        }

        lseek(zipFd, eocd.offsetOfStartCD, SEEK_SET);
        for (int i = 0; i < eocd.totalEntries; i++) {
            ZipCentralDirHeader cdh;
            if (read(zipFd, &cdh, sizeof(cdh)) != sizeof(cdh)) break;

            std::string fileName(cdh.fileNameLength, '\0');
            read(zipFd, &fileName[0], cdh.fileNameLength);
            lseek(zipFd, cdh.extraFieldLength + cdh.fileCommentLength, SEEK_CUR);

            uint32_t nextCD = (uint32_t)lseek(zipFd, 0, SEEK_CUR);

            // Extract this entry: Robust against garbled LFH by falling back to CDH metadata
            lseek(zipFd, cdh.relativeOffset, SEEK_SET);
            ZipLocalHeader lfh;
            bool lfhValid = (read(zipFd, &lfh, sizeof(lfh)) == sizeof(lfh) && lfh.signature == 0x04034b50);

            uint32_t compSize = (lfhValid && lfh.compressedSize > 0) ? lfh.compressedSize : cdh.compressedSize;
            uint32_t uncompSize = (lfhValid && lfh.uncompressedSize > 0) ? lfh.uncompressedSize : cdh.uncompressedSize;
            uint16_t method = (lfhValid && (lfh.method == 0 || lfh.method == 8)) ? lfh.method : cdh.method;

            if (lfhValid) {
                lseek(zipFd, lfh.fileNameLength + lfh.extraFieldLength, SEEK_CUR);
            } else {
                // If LFH was tampered with, skip past relative offset + LFH size + fileNameLength
                lseek(zipFd, cdh.relativeOffset + sizeof(ZipLocalHeader) + cdh.fileNameLength + cdh.extraFieldLength, SEEK_SET);
            }

            std::string outPath = destDir + "/" + fileName;

            // Ensure parent directory exists (Simplified)
            size_t lastSlash = outPath.find_last_of('/');
            if (lastSlash != std::string::npos) {
                std::string parentDir = outPath.substr(0, lastSlash);
                // In a real app, we'd recursively mkdir. Here we assume destDir exists.
            }

            int outFd = open(outPath.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0666);
            if (outFd < 0) {
                LOGE("Failed to create output file %s: %s", fileName.c_str(), strerror(errno));
                lseek(zipFd, nextCD, SEEK_SET);
                continue;
            }

            if (method == 0) { // Store
                unsigned char buf[BUFFER_SIZE];
                uint32_t remaining = uncompSize > 0 ? uncompSize : compSize;
                while (remaining > 0) {
                    uint32_t toRead = std::min((uint32_t)BUFFER_SIZE, remaining);
                    ssize_t n = read(zipFd, buf, toRead);
                    if (n <= 0) break;
                    write(outFd, buf, n);
                    remaining -= n;
                }
            } else { // Deflate
                z_stream strm;
                memset(&strm, 0, sizeof(strm));
                if (inflateInit2(&strm, -15) != Z_OK) {
                    LOGE("inflateInit2 failed for %s", fileName.c_str());
                    close(outFd);
                    lseek(zipFd, nextCD, SEEK_SET);
                    continue;
                }

                unsigned char in[BUFFER_SIZE];
                unsigned char out[BUFFER_SIZE];
                uint32_t remaining = compSize;

                while (remaining > 0) {
                    uint32_t toRead = std::min((uint32_t)BUFFER_SIZE, remaining);
                    ssize_t n = read(zipFd, in, toRead);
                    if (n <= 0) break;
                    strm.avail_in = (uInt)n;
                    strm.next_in = in;
                    remaining -= n;

                    int ret;
                    do {
                        strm.avail_out = BUFFER_SIZE;
                        strm.next_out = out;
                        ret = inflate(&strm, Z_NO_FLUSH);
                        if (ret == Z_NEED_DICT || ret == Z_DATA_ERROR || ret == Z_MEM_ERROR) break;
                        write(outFd, out, BUFFER_SIZE - strm.avail_out);
                    } while (strm.avail_out == 0);
                    if (ret == Z_STREAM_END) break;
                }
                inflateEnd(&strm);
            }

            close(outFd);
            lseek(zipFd, nextCD, SEEK_SET);
        }

        close(zipFd);
        LOGI("Z-Core V3: ZIP extraction complete.");
        return true;
    }
}
