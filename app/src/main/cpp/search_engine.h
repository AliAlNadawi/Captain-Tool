#ifndef ZCORE_SEARCH_ENGINE_H
#define ZCORE_SEARCH_ENGINE_H

#include <jni.h>
#include <string>
#include <atomic>
#include <regex>

class SearchEngine {
public:
    struct Options {
        bool searchSubdirs;
        bool advancedSearch;
        long minSize;
        long maxSize;
        std::string textToFind;
        bool matchCase;
        bool isRegex;
    };

    static void startSearch(JNIEnv* env, const std::string& rootPath, const std::string& query,
                          const Options& options, jobject callback);
    static void stopSearch();
    static bool isCancelled();

private:
    static std::atomic<bool> searchCancelled;
    static std::atomic<int> foundCount;

    static void searchRecursive(JNIEnv* env, const std::string& path, const std::string& query,
                               const Options& options, jobject callback, jmethodID midMatch,
                               jmethodID midProgress, const std::regex& nameRegex);

    static bool matchesName(const std::string& fileName, const std::string& query, const std::regex& nameRegex);
    static bool matchesContent(const std::string& filePath, const std::string& textToFind, bool matchCase);
    static std::regex createNameRegex(const std::string& query, bool matchCase);
};

#endif //ZCORE_SEARCH_ENGINE_H
