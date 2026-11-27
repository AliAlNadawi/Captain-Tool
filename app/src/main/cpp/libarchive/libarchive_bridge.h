#ifndef Z_LIBARCHIVE_BRIDGE_H
#define Z_LIBARCHIVE_BRIDGE_H

#include <string>
#include <vector>

namespace ZArchive {

    /**
     * Z-Archiving Pro: libarchive Bridge
     * Handles ISO, WIM, DMG, and other advanced formats.
     */
    class LibArchiveEngine {
    public:
        static bool Extract(const std::string& archivePath, const std::string& destDir, const std::string& password);
        static std::vector<std::string> ListEntries(const std::string& archivePath, const std::string& password);
    };

}

#endif // Z_LIBARCHIVE_BRIDGE_H
