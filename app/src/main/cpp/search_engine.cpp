#include "search_engine.h"
#include <dirent.h>
#include <sys/stat.h>
#include <fnmatch.h>
#include <fcntl.h>
#include <unistd.h>
#include <sys/mman.h>
#include <android/log.h>
#include <cstring>
#include <algorithm>

#define LOG_TAG "ZCore-Search"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)

std::atomic<bool> SearchEngine::searchCancelled(false);
std::atomic<int> SearchEngine::foundCount(0);

void SearchEngine::startSearch(JNIEnv* env, const std::string& rootPath, const std::string& query,
                             const Options& options, jobject callback) {
    LOGI("Search started: root=%s, query=%s", rootPath.c_str(), query.c_str());
    searchCancelled = false;
    foundCount = 0;

    jclass cbClass = env->GetObjectClass(callback);
    jmethodID midMatch = env->GetMethodID(cbClass, "onMatchFound", "(Ljava/lang/String;JJZ)V");
    jmethodID midProgress = env->GetMethodID(cbClass, "onProgress", "(Ljava/lang/String;I)V");
    jmethodID midFinished = env->GetMethodID(cbClass, "onFinished", "()V");

    std::regex nameReg;
    if (options.isRegex) {
        try {
            nameReg = std::regex(query, options.matchCase ? std::regex::ECMAScript : std::regex::icase);
        } catch (...) {
            // Invalid regex, fallback to literal
        }
    }

    searchRecursive(env, rootPath, query, options, callback, midMatch, midProgress, nameReg);

    if (!searchCancelled) {
        env->CallVoidMethod(callback, midFinished);
    }

    env->DeleteLocalRef(cbClass);
}

void SearchEngine::stopSearch() {
    searchCancelled = true;
}

bool SearchEngine::isCancelled() {
    return searchCancelled.load();
}

void SearchEngine::searchRecursive(JNIEnv* env, const std::string& path, const std::string& query,
                                  const Options& options, jobject callback, jmethodID midMatch,
                                  jmethodID midProgress, const std::regex& nameReg) {
    if (searchCancelled) return;

    DIR* dir = opendir(path.c_str());
    if (!dir) return;

    // Send progress update
    jstring jPath = env->NewStringUTF(path.c_str());
    env->CallVoidMethod(callback, midProgress, jPath, foundCount.load());
    env->DeleteLocalRef(jPath);

    struct dirent* entry;
    while ((entry = readdir(dir)) != nullptr) {
        if (searchCancelled) break;

        if (strcmp(entry->d_name, ".") == 0 || strcmp(entry->d_name, "..") == 0) continue;

        std::string fullPath = path;
        if (fullPath.back() != '/') fullPath += "/";
        fullPath += entry->d_name;

        struct stat st;
        if (lstat(fullPath.c_str(), &st) != 0) continue;

        bool isDir = S_ISDIR(st.st_mode);
        bool match = false;

        // 1. Name Match
        if (options.isRegex) {
            try {
                match = std::regex_search(entry->d_name, nameReg);
            } catch (...) {
                match = false;
            }
        } else if (query.find('|') != std::string::npos) {
            std::string name = entry->d_name;
            if (!options.matchCase) std::transform(name.begin(), name.end(), name.begin(), ::tolower);

            size_t start = 0;
            size_t end = query.find('|');
            while (true) {
                std::string part = query.substr(start, end - start);
                if (!options.matchCase) std::transform(part.begin(), part.end(), part.begin(), ::tolower);

                if (part.find('*') != std::string::npos || part.find('?') != std::string::npos) {
                    if (fnmatch(part.c_str(), entry->d_name, FNM_NOESCAPE | (options.matchCase ? 0 : FNM_CASEFOLD)) == 0) {
                        match = true;
                        break;
                    }
                } else if (name.find(part) != std::string::npos) {
                    match = true;
                    break;
                }

                if (end == std::string::npos) break;
                start = end + 1;
                end = query.find('|', start);
            }
        } else if (query.find('*') != std::string::npos || query.find('?') != std::string::npos) {
            match = (fnmatch(query.c_str(), entry->d_name, FNM_NOESCAPE | (options.matchCase ? 0 : FNM_CASEFOLD)) == 0);
        } else {
            std::string name = entry->d_name;
            std::string q = query;
            if (!options.matchCase) {
                std::transform(name.begin(), name.end(), name.begin(), ::tolower);
                std::transform(q.begin(), q.end(), q.begin(), ::tolower);
            }
            match = (name.find(q) != std::string::npos);
        }

        // 2. Advanced Filters
        if (match && options.advancedSearch) {
            if (!isDir) {
                if (options.minSize > 0 && (long long)st.st_size < options.minSize) match = false;
                if (options.maxSize > 0 && (long long)st.st_size > options.maxSize) match = false;

                if (match && !options.textToFind.empty()) {
                    match = matchesContent(fullPath, options.textToFind, options.matchCase);
                }
            } else if (!options.textToFind.empty()) {
                match = false;
            }
        }

        if (match) {
            foundCount++;
            jstring jFullPath = env->NewStringUTF(fullPath.c_str());
            env->CallVoidMethod(callback, midMatch, jFullPath, (jlong)st.st_size, (jlong)st.st_mtime, (jboolean)isDir);
            env->DeleteLocalRef(jFullPath);
        }

        if (isDir && options.searchSubdirs) {
            searchRecursive(env, fullPath, query, options, callback, midMatch, midProgress, nameReg);
        }
    }

    closedir(dir);
}

bool SearchEngine::matchesContent(const std::string& filePath, const std::string& textToFind, bool matchCase) {
    int fd = open(filePath.c_str(), O_RDONLY);
    if (fd < 0) return false;
    struct stat st;
    if (fstat(fd, &st) != 0 || st.st_size == 0 || st.st_size > 50 * 1024 * 1024) {
        close(fd); return false;
    }
    void* addr = mmap(NULL, st.st_size, PROT_READ, MAP_PRIVATE, fd, 0);
    if (addr == MAP_FAILED) { close(fd); return false; }

    bool found = false;
    const char* data = static_cast<const char*>(addr);
    size_t fileSize = (size_t)st.st_size;
    size_t searchLen = textToFind.length();

    if (searchLen > fileSize) {
        munmap(addr, st.st_size);
        close(fd);
        return false;
    }

    if (matchCase) {
        auto it = std::search(data, data + fileSize, textToFind.begin(), textToFind.end());
        found = (it != data + fileSize);
    } else {
        std::string textLower = textToFind;
        std::transform(textLower.begin(), textLower.end(), textLower.begin(), ::tolower);
        for (size_t i = 0; i <= fileSize - searchLen; ++i) {
            bool m = true;
            for (size_t j = 0; j < searchLen; ++j) {
                if (tolower(data[i + j]) != textLower[j]) { m = false; break; }
            }
            if (m) { found = true; break; }
        }
    }
    munmap(addr, st.st_size); close(fd); return found;
}
