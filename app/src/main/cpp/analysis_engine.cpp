#include "analysis_engine.h"
#include <algorithm>
#include <regex>

namespace captain {

AnalysisEngine& AnalysisEngine::getInstance() {
    static AnalysisEngine instance;
    return instance;
}

AnalysisEngine::AnalysisEngine() {
    initRules();
}

void AnalysisEngine::initRules() {
    rules = {
        // --- AndroidX & Architecture Components ---
        {"Landroidx/", "AndroidX", "Android Framework"},
        {"Landroid/support/", "Android Support", "Android Framework"},
        {"Landroid/arch/", "Android Arch", "Android Framework"},
        {"Lcom/google/android/material/", "Material Components", "UI Library"},

        // --- Kotlin Runtime & Coroutines ---
        {"Lkotlin/", "Kotlin Standard Library", "Language Runtime"},
        {"Lkotlinx/coroutines/", "Kotlin Coroutines", "Asynchronous"},
        {"Lkotlinx/serialization/", "Kotlin Serialization", "Serialization"},

        // --- Networking & HTTP ---
        {"Lokhttp3/", "OkHttp", "Networking"},
        {"Lokio/", "Okio", "I/O Library"},
        {"Lretrofit2/", "Retrofit", "Networking"},
        {"Lcom/android/volley/", "Volley", "Networking"},
        {"Lorg/apache/http/", "Apache HTTP", "Networking"},

        // --- Google & Firebase ---
        {"Lcom/google/android/gms/", "Google Play Services", "Platform SDK"},
        {"Lcom/google/firebase/", "Firebase SDK", "Backend Services"},
        {"Lcom/google/android/play/", "Google Play Core", "Platform SDK"},

        // --- Dependency Injection ---
        {"Ldagger/", "Dagger", "Dependency Injection"},
        {"Ljavax/inject/", "Javax Inject", "Dependency Injection"},

        // --- Reactive Programming ---
        {"Lio/reactivex/", "RxJava 2/3", "Reactive Programming"},
        {"Lrx/", "RxJava 1", "Reactive Programming"},

        // --- Image Loading ---
        {"Lcom/bumptech/glide/", "Glide", "Image Loading"},
        {"Lcom/squareup/picasso/", "Picasso", "Image Loading"},
        {"Lcoil/", "Coil", "Image Loading"},
        {"Lcom/facebook/drawee/", "Fresco Drawee", "Image Loading"},
        {"Lcom/facebook/imagepipeline/", "Fresco Pipeline", "Image Loading"},

        // --- JSON & Serialization ---
        {"Lcom/google/gson/", "Gson", "Serialization"},
        {"Lcom/squareup/moshi/", "Moshi", "Serialization"},
        {"Lcom/fasterxml/jackson/", "Jackson", "Serialization"},
        {"Lorg/json/", "Org.JSON", "Serialization"},
        {"Lcom/google/protobuf/", "Protobuf", "Serialization"},

        // --- Database & Storage ---
        {"Landroidx/room/", "Room Database", "Database"},
        {"Lio/realm/", "Realm Database", "Database"},
        {"Lnet/sqlcipher/", "SQLCipher", "Database"},

        // --- Animation & UI ---
        {"Lcom/airbnb/lottie/", "Lottie", "Animation"},

        // --- Utilities & Crypto ---
        {"Lcom/google/common/", "Guava", "Utilities"},
        {"Lorg/bouncycastle/", "BouncyCastle", "Cryptography"},
        {"Lorg/apache/commons/", "Apache Commons", "Utilities"},

        // --- Ad Networks & Monetization ---
        {"Lcom/google/android/gms/ads/", "Google AdMob", "Ad Network"},
        {"Lcom/facebook/ads/", "Facebook Audience Network", "Ad Network"},
        {"Lcom/unity3d/ads/", "Unity Ads", "Ad Network"},
        {"Lcom/unity3d/services/", "Unity Services", "Ad Network"},
        {"Lcom/applovin/", "AppLovin", "Ad Network"},
        {"Lcom/ironsource/", "ironSource", "Ad Network"},
        {"Lcom/mbridge/msdk/", "Mintegral", "Ad Network"},
        {"Lcom/vungle/", "Vungle", "Ad Network"},
        {"Lcom/inmobi/", "InMobi", "Ad Network"},
        {"Lcom/startapp/", "StartApp", "Ad Network"},
        {"Lcom/chartboost/", "Chartboost", "Ad Network"},
        {"Lcom/tapjoy/", "Tapjoy", "Ad Network"},
        {"Lcom/fyber/", "Fyber", "Ad Network"},
        {"Lcom/bytedance/sdk/", "Pangle / TikTok Ad", "Ad Network"},

        // --- Analytics & Trackers ---
        {"Lcom/appsflyer/", "AppsFlyer", "Analytics / Attribution"},
        {"Lcom/adjust/sdk/", "Adjust", "Analytics / Attribution"},
        {"Lio/branch/", "Branch", "Deep Linking / Attribution"},
        {"Lcom/flurry/", "Flurry", "Analytics"},
        {"Lcom/mixpanel/", "Mixpanel", "Analytics"},
        {"Lcom/crashlytics/", "Crashlytics", "Crash Reporting"},
        {"Lcom/bugsnag/", "Bugsnag", "Crash Reporting"}
    };

    boilerplateSuffixes = {
        "_ViewBinding;",
        "_Factory;",
        "_MembersInjector;",
        "BindingImpl;",
        "DataBinderMapperImpl;",
        "/R;",
        "/R$;",
        "/BuildConfig;",
        "/Manifest;",
        "/Manifest$;"
    };
}

bool AnalysisEngine::isBoilerplateOrObfuscated(const std::string& descriptor) {
    // Check boilerplate suffixes
    for (const auto& suffix : boilerplateSuffixes) {
        if (descriptor.size() >= suffix.size() &&
            descriptor.compare(descriptor.size() - suffix.size(), suffix.size(), suffix) == 0) {
            return true;
        }
    }

    // Check inner synthetic lambda / binding
    if (descriptor.find("$$ExternalSynthetic") != std::string::npos ||
        descriptor.find("$$Lambda$") != std::string::npos ||
        descriptor.find("$Companion;") != std::string::npos && descriptor.size() < 25) {
        return false; // keep companions if they belong to app
    }

    return false;
}

ClassClassification AnalysisEngine::classifyClass(const std::string& descriptor) {
    ClassClassification result;
    result.descriptor = descriptor;
    result.isLibrary = false;
    result.isObfuscatedNoise = false;

    // Check known library rules
    for (const auto& rule : rules) {
        if (descriptor.rfind(rule.prefix, 0) == 0) { // starts_with
            result.isLibrary = true;
            result.libraryName = rule.name;
            result.category = rule.category;
            return result;
        }
    }

    // Check boilerplate
    if (isBoilerplateOrObfuscated(descriptor)) {
        result.isLibrary = true;
        result.libraryName = "Generated Boilerplate";
        result.category = "Compiler Artifact";
        result.isObfuscatedNoise = true;
        return result;
    }

    // Check single-letter root class obfuscation noise (e.g. L/a;, La/b/c;)
    size_t lastSlash = descriptor.find_last_of('/');
    if (lastSlash != std::string::npos && lastSlash < descriptor.size() - 1) {
        std::string className = descriptor.substr(lastSlash + 1);
        if (!className.empty() && className.back() == ';') className.pop_back();
        // If the path contains very short obfuscated names
        if (className.length() <= 2 && descriptor.find('/') == 1) {
            // E.g. La/a;
            result.isObfuscatedNoise = true;
        }
    }

    return result;
}

std::vector<ClassClassification> AnalysisEngine::classifyClasses(const std::vector<std::string>& descriptors) {
    std::lock_guard<std::mutex> lock(engineMutex);
    std::vector<ClassClassification> results;
    results.reserve(descriptors.size());
    for (const auto& d : descriptors) {
        results.push_back(classifyClass(d));
    }
    return results;
}

std::vector<std::string> AnalysisEngine::extractEndpoints(const std::vector<std::string>& strings) {
    std::vector<std::string> endpoints;
    std::unordered_set<std::string> seen;

    for (const auto& str : strings) {
        if (str.size() < 8) continue;
        if (str.rfind("http://", 0) == 0 ||
            str.rfind("https://", 0) == 0 ||
            str.rfind("ws://", 0) == 0 ||
            str.rfind("wss://", 0) == 0) {
            
            // Ignore standard schema definitions and common namespaces
            if (str.find("schemas.android.com") != std::string::npos ||
                str.find("www.w3.org") != std::string::npos ||
                str.find("apache.org") != std::string::npos) {
                continue;
            }

            if (seen.insert(str).second) {
                endpoints.push_back(str);
            }
        }
    }
    return endpoints;
}

} // namespace captain
