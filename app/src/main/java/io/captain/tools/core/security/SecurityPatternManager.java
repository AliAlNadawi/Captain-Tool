package io.captain.tools.core.security;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import io.captain.tools.model.AnalysisResult;

public class SecurityPatternManager {

    public static class SecurityPattern {
        public final String name;
        public final Pattern pattern;
        public final int riskScore;
        public final AnalysisResult.Category category;
        public final String description;

        public SecurityPattern(String name, String regex, int score, AnalysisResult.Category cat, String desc) {
            this.name = name;
            this.pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
            this.riskScore = score;
            this.category = cat;
            this.description = desc;
        }
    }

    private static final List<SecurityPattern> patterns = new ArrayList<>();

    static {
        // --- NETWORK & TRACKING ---
        patterns.add(new SecurityPattern("URL Tracker", "https?://[\\\\w\\\\.-]+(?:\\\\.[\\\\w\\\\.-]+)+[\\\\w\\\\-\\\\._~:/?#[\\\\\\\\]@!\\\\$&\u0027\\\\(\\\\)\\\\*\\\\+,;\u003d]+", 20, AnalysisResult.Category.NETWORK, "Potential server communication found."));
        patterns.add(new SecurityPattern("IP Address", "\\\\b(?:[0-9]{1,3}\\\\.){3}[0-9]{1,3}\\\\b", 40, AnalysisResult.Category.NETWORK, "Hardcoded IP address detected. Often used by malware to bypass DNS."));
        
        // --- TOKENS & KEYS ---
        patterns.add(new SecurityPattern("Telegram Token", "[0-9]{7,10}:[a-zA-Z0-9_-]{35}", 90, AnalysisResult.Category.NETWORK, "Telegram Bot Token found! High risk of data theft if abused."));
        patterns.add(new SecurityPattern("Firebase Key", "AIza[0-9A-Za-z\\\\-_]{35}", 50, AnalysisResult.Category.NETWORK, "Firebase API Key detected."));
        patterns.add(new SecurityPattern("Google API Key", "AIza[0-9A-Za-z\\\\-_]{35}", 50, AnalysisResult.Category.NETWORK, "Google Cloud API Key detected."));

        // --- SUSPICIOUS BEHAVIOR ---
        patterns.add(new SecurityPattern("Shell Execution", "Runtime\\\\.getRuntime\\\\(\\\\)\\\\.exec|ProcessBuilder", 70, AnalysisResult.Category.PROTECTION, "App can execute shell commands. Potential root abuse or malware activity."));
        patterns.add(new SecurityPattern("Dynamic Loading", "DexClassLoader|PathClassLoader", 60, AnalysisResult.Category.PROTECTION, "Dynamic code loading detected. Common in plug-ins but also used to hide malware."));
        patterns.add(new SecurityPattern("Native Library Load", "System\\\\.loadLibrary|System\\\\.load", 30, AnalysisResult.Category.MISC, "App loads native C/C++ libraries."));
    }

    public static List<SecurityPattern> getPatterns() {
        return patterns;
    }
}
