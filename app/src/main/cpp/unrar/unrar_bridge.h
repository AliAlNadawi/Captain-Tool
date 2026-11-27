#ifndef Z_UNRAR_BRIDGE_H
#define Z_UNRAR_BRIDGE_H

#include <string>

namespace ZArchive {

    /**
     * Decompresses a RAR archive (including RAR5).
     * @param archivePath Path to the RAR file.
     * @param destDir Target directory.
     * @param password Optional password.
     * @return true if successful.
     */
    bool DecompressRar(const std::string& archivePath, const std::string& destDir, const std::string& password);

}

#endif // Z_UNRAR_BRIDGE_H
