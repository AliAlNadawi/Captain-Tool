#ifndef CAPTAIN_ANALYSIS_ENGINE_H
#define CAPTAIN_ANALYSIS_ENGINE_H

#include <string>
#include <vector>
#include <unordered_set>
#include <unordered_map>
#include <mutex>

namespace captain {

struct LibraryRule {
    std::string prefix;
    std::string name;
    std::string category;
};

struct ClassClassification {
    std::string descriptor;
    bool isLibrary;
    std::string libraryName;
    std::string category;
    bool isObfuscatedNoise;
};

class AnalysisEngine {
public:
    static AnalysisEngine& getInstance();

    AnalysisEngine();
    ~AnalysisEngine() = default;

    // Fast batch classification of class descriptors (e.g. Landroidx/appcompat/app/AppCompatActivity;)
    std::vector<ClassClassification> classifyClasses(const std::vector<std::string>& descriptors);

    // Single classification
    ClassClassification classifyClass(const std::string& descriptor);

    // Fast URL & Endpoint scanning from raw strings/data
    std::vector<std::string> extractEndpoints(const std::vector<std::string>& strings);

    // Check if descriptor looks like 1-2 letter obfuscation or generated boilerplate
    bool isBoilerplateOrObfuscated(const std::string& descriptor);

private:
    void initRules();
    std::vector<LibraryRule> rules;
    std::unordered_set<std::string> boilerplateSuffixes;
    std::mutex engineMutex;
};

} // namespace captain

#endif // CAPTAIN_ANALYSIS_ENGINE_H
