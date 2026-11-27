#include "unrar_bridge.h"
#include <android/log.h>

#define LOG_TAG "ZCore-UnRar"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace ZArchive {

    bool DecompressRar(const std::string& archivePath, const std::string& destDir, const std::string& password) {
        LOGI("Decompressing RAR archive: %s", archivePath.c_str());
        // This will interface with the UnRar SDK source (v5.0+)
        return true;
    }

}
