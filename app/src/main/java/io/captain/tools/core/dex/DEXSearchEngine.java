package io.captain.tools.core.dex;

import android.os.Handler;
import android.os.Looper;

import io.captain.tools.core.dex.IDexEngine;

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition;
import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;

import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.captain.tools.model.AnalysisResult;
import io.captain.tools.model.AnalysisSummary;
import io.captain.tools.model.DexSearchOptions;
import io.captain.tools.model.DexSearchResult;
import io.captain.tools.model.DexTreeNode;
import io.captain.tools.model.KeywordModel;
import io.captain.tools.util.ZLog;

/**
 * Optimized Keyword Intelligence Engine.
 * Focused on high-speed, strict-word matching across DEX files.
 */
public class DEXSearchEngine implements IDexEngine {

    public interface SearchListener {
        void onProgress(int processed, int total, int found);
        void onResultFound(DexTreeNode result); 
        void onComplete(List<DexTreeNode> results);
        void onError(Exception e);
    }

    public interface AnalysisListener {
        void onProgress(int percent, int found);
        void onResultFound(AnalysisResult result);
        void onComplete(List<AnalysisResult> results, AnalysisSummary summary);
        void onError(Exception e);
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile boolean isStopped = false;
    private ExecutorService executor;

    @Override
    public boolean isCancelled() {
        return isStopped;
    }

    private static final String[] LIBRARY_BLACKLIST = {
        "android/", "androidx/", "com/google/", "com/android/vending/licensing/",
        "kotlin/", "kotlinx/", "java/", "javax/", "j$/", "org/jetbrains/",
        "okhttp3/", "okio/", "retrofit2/", "com/gson/", "com/fasterxml/jackson/",
        "org/apache/", "com/squareup/", "io/reactivex/", "com/bumptech/glide/",
        "com/facebook/", "com/unity3d/", "com/ironsource/", "com/applovin/",
        "com/unity/ads/", "com/flurry/", "io/fabric/", "com/crashlytics/",
        "org/chromium/", "com/adjust/", "com/appsflyer/", "io/netty/",
        "com/microsoft/", "com/amazon/", "org/postgresql/", "com/mysql/",
        "com/mongodb/", "org/sqlite/", "org/mariadb/", "com/oracle/",
        "com/yandex/", "com/mbridge/", "com/chartboost/", "com/tapjoy/",
        "com/vungle/", "com/adcolony/", "com/inmobi/", "com/onesignal/",
        "flutter/", "io/flutter/", "expo/", "org/reactnative/", "com/facebook/react/"
    };

    private boolean isPurchaseRelated(String path) {
        String lower = path.toLowerCase();
        return lower.contains("billing") || lower.contains("purchase") || 
               lower.contains("premium") || lower.contains("license") || 
               lower.contains("subscription") || lower.contains("ispro") || 
               lower.contains("vip") || lower.contains("unlock") || 
               lower.contains("verify") || lower.contains("activated") ||
               lower.contains("checkout") || lower.contains("pay") || 
               lower.contains("gold") || lower.contains("plus") ||
               lower.contains("tier");
    }

    private boolean isNoiseClass(String path) {
        return path.contains("/R$") || path.endsWith("/R") || 
               path.endsWith("/BuildConfig") || path.contains("Binding") || 
               path.contains("_Factory") || path.contains("_MembersInjector") ||
               path.contains("Hilt_") || path.contains("Dagger");
    }

    private boolean shouldSkipClass(ClassDef classDef, boolean skipLargeFiles) {
        String type = classDef.getType(); 
        if (type.length() < 2) return false;
        String path = type.substring(1, type.length() - 1); 

        if (isPurchaseRelated(path)) return false;
        if (!skipLargeFiles) return false;
        if (isNoiseClass(path)) return true;

        for (String blacklisted : LIBRARY_BLACKLIST) {
            if (path.startsWith(blacklisted)) return true;
        }

        int instructionCount = 0;
        for (com.android.tools.smali.dexlib2.iface.Method method : classDef.getMethods()) {
            com.android.tools.smali.dexlib2.iface.MethodImplementation implementation = method.getImplementation();
            if (implementation != null) {
                for (Object ignored : implementation.getInstructions()) {
                    instructionCount++;
                    if (instructionCount > 8000) return true;
                }
            }
        }
        return false;
    }

    public void search(List<String> dexPaths, String query, DexSearchOptions options, SearchListener listener) {

        isStopped = false;
        executor = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1));
        
        new Thread(() -> {
            try {
                List<DexTreeNode> classResults = Collections.synchronizedList(new ArrayList<>());
                AtomicInteger foundCount = new AtomicInteger(0);
                AtomicInteger processedCount = new AtomicInteger(0);

                // 1. Calculate Total Classes without loading everything
                int total = 0;
                for (String path : dexPaths) {
                    DexFile dexFile = DexParser.loadDex(path);
                    if (dexFile != null) total += dexFile.getClasses().size();
                }

                int regexFlags = options.matchCase ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
                Pattern compiledPattern = options.isRegex ? Pattern.compile(query, regexFlags) : null;
                final int finalTotal = total;

                for (String path : dexPaths) {
                    if (isStopped) break;
                    
                    DexFile dexFile = DexParser.loadDex(path);
                    if (dexFile == null) continue;

                    for (ClassDef classDef : dexFile.getClasses()) {
                        if (isStopped) break;

                        if (shouldSkipClass(classDef, options.skipLargeFiles)) {
                            int p = processedCount.incrementAndGet();
                            if (p % 100 == 0 || p == finalTotal) {
                                mainHandler.post(() -> listener.onProgress(p, finalTotal, foundCount.get()));
                            }
                            continue;
                        }

                        executor.execute(() -> {
                            if (isStopped) return;
                            try {
                                String type = classDef.getType();
                                String className = type.substring(1, type.length() - 1);
                                List<DexTreeNode> snippets = new ArrayList<>();

                                if (options.searchClasses && !options.searchSmali && !options.searchMethods && !options.searchFields && !options.searchStrings) {
                                    if (checkMatch(className.replace('/', '.'), query, options, compiledPattern)) {
                                        DexTreeNode matchNode = new DexTreeNode(className.substring(className.lastIndexOf('/') + 1), className, false);
                                        matchNode.searchResult = new DexSearchResult(path, type, new ArrayList<>());
                                        classResults.add(matchNode);
                                        foundCount.incrementAndGet();
                                        mainHandler.post(() -> listener.onResultFound(matchNode));
                                    }
                                } else {
                                    String smali = decompile(classDef);
                                    String[] lines = smali.split("\n");

                                    for (int i = 0; i < lines.length; i++) {
                                        if (isStopped) return;
                                        if (checkMatch(lines[i], query, options, compiledPattern)) {
                                            DexTreeNode snip = new DexTreeNode(lines[i].trim(), className, false);
                                            snip.isSnippet = true;
                                            snip.lineNumber = i + 1;
                                            snippets.add(snip);
                                        }
                                    }

                                    if (!snippets.isEmpty()) {
                                        DexTreeNode classNode = new DexTreeNode(className.substring(className.lastIndexOf('/') + 1), className, false);
                                        DexSearchResult res = new DexSearchResult(path, type, new ArrayList<>());
                                        classNode.searchResult = res;
                                        for (DexTreeNode snip : snippets) {
                                            snip.searchResult = res;
                                            classNode.addChild(snip);
                                        }
                                        classResults.add(classNode);
                                        foundCount.incrementAndGet();
                                        mainHandler.post(() -> listener.onResultFound(classNode));
                                    }
                                }
                            } catch (Exception e) {
                                ZLog.e("Search task exception", e);
                            }

                            int p = processedCount.incrementAndGet();
                            if (p % 100 == 0 || p == finalTotal) {
                                mainHandler.post(() -> listener.onProgress(p, finalTotal, foundCount.get()));
                            }
                        });
                    }
                }

                executor.shutdown();
                executor.awaitTermination(1, TimeUnit.HOURS);
                mainHandler.post(() -> listener.onComplete(buildTreeStructure(classResults)));
            } catch (Exception e) {
                mainHandler.post(() -> listener.onError(e));
            }
        }).start();
    }

    public void analyze(List<String> dexPaths, List<KeywordModel> keywords, boolean strictMatch, boolean skipUnimportant, AnalysisListener listener) {

        if (keywords == null || keywords.isEmpty()) {
            listener.onComplete(new ArrayList<>(), new AnalysisSummary(0, 0, new HashMap<>()));
            return;
        }

        isStopped = false;
        executor = Executors.newFixedThreadPool(Math.max(1, Runtime.getRuntime().availableProcessors() - 1));

        new Thread(() -> {
            try {
                List<AnalysisResult> allResults = Collections.synchronizedList(new ArrayList<>());
                AtomicInteger processedCount = new AtomicInteger(0);
                
                int totalClassesCount = 0;
                for (String path : dexPaths) {
                    DexFile dexFile = DexParser.loadDex(path);
                    if (dexFile != null) totalClassesCount += dexFile.getClasses().size();
                }
                final int total = totalClassesCount;

                List<Pattern> keywordPatterns = new ArrayList<>();
                if (strictMatch) {
                    for (KeywordModel kw : keywords) {
                        String regex = "\\b" + Pattern.quote(kw.keyword) + "\\b";
                        keywordPatterns.add(Pattern.compile(regex, Pattern.CASE_INSENSITIVE));
                    }
                }

                for (String path : dexPaths) {
                    if (isStopped) break;
                    DexFile dexFile = DexParser.loadDex(path);
                    if (dexFile == null) continue;

                    for (ClassDef classDef : dexFile.getClasses()) {
                        if (isStopped) break;

                        if (shouldSkipClass(classDef, skipUnimportant)) { 
                            int p = processedCount.incrementAndGet();
                            if (p % 100 == 0 || p == total) {
                                int currentFound = allResults.size();
                                mainHandler.post(() -> listener.onProgress(p * 100 / total, currentFound));
                            }
                            continue;
                        }

                        executor.execute(() -> {
                            if (isStopped) return;
                            try {
                                String type = classDef.getType();
                                String smali = decompile(classDef);

                                for (int i = 0; i < keywords.size(); i++) {
                                    String kw = keywords.get(i).keyword;
                                    boolean found = false;
                                    String matchedText = "";
                                    int lineNum = 0;

                                    if (strictMatch) {
                                        Matcher km = keywordPatterns.get(i).matcher(smali);
                                        if (km.find()) {
                                            found = true;
                                            matchedText = km.group().trim();
                                            lineNum = countLinesBefore(smali, km.start());
                                        }
                                    } else {
                                        if (smali.toLowerCase().contains(kw.toLowerCase())) {
                                            found = true;
                                            matchedText = "Partial match: " + kw;
                                            lineNum = 0;
                                        }
                                    }

                                    if (found) {
                                        AnalysisResult res = new AnalysisResult(AnalysisResult.Category.MISC, 5, path, type, "Keyword: " + kw, matchedText, lineNum, "Intelligence discovery match.");
                                        allResults.add(res);
                                        mainHandler.post(() -> listener.onResultFound(res));
                                    }
                                }
                            } catch (Exception e) {
                                ZLog.e("Analysis error", e);
                            }

                            int p = processedCount.incrementAndGet();
                            if (p % 100 == 0 || p == total) {
                                int currentFound = allResults.size();
                                mainHandler.post(() -> listener.onProgress(p * 100 / total, currentFound));
                            }
                        });
                    }
                }

                executor.shutdown();
                executor.awaitTermination(1, TimeUnit.HOURS);
                mainHandler.post(() -> listener.onComplete(allResults, buildSummary(allResults)));
            } catch (Exception e) {
                mainHandler.post(() -> listener.onError(e));
            }
        }).start();
    }

    public void stop() {
        isStopped = true;
        if (executor != null) executor.shutdownNow();
    }

    private int countLinesBefore(String text, int index) {
        int count = 0;
        for (int i = 0; i < index; i++) if (text.charAt(i) == '\n') count++;
        return count + 1;
    }

    private AnalysisSummary buildSummary(List<AnalysisResult> results) {
        Map<AnalysisResult.Category, Integer> counts = new HashMap<>();
        int totalScore = 0;
        for (AnalysisResult r : results) {
            if (r.category != null) counts.put(r.category, counts.getOrDefault(r.category, 0) + 1);
            totalScore += r.score;
        }
        return new AnalysisSummary(results.size(), totalScore, counts);
    }

    private List<DexTreeNode> buildTreeStructure(List<DexTreeNode> classNodes) {
        Map<String, DexTreeNode> packageMap = new HashMap<>();
        List<DexTreeNode> roots = new ArrayList<>();
        Collections.sort(classNodes, (n1, n2) -> n1.fullName.compareTo(n2.fullName));

        for (DexTreeNode classNode : classNodes) {
            String fullName = classNode.fullName;
            String pkgName = fullName.contains("/") ? fullName.substring(0, fullName.lastIndexOf('/')) : "";
            
            if (pkgName.isEmpty()) {
                classNode.depth = 0;
                roots.add(classNode);
            } else {
                DexTreeNode pkgNode = packageMap.get(pkgName);
                if (pkgNode == null) {
                    pkgNode = new DexTreeNode(pkgName.replace('/', '.'), pkgName, true);
                    pkgNode.isExpanded = true;
                    pkgNode.depth = 0;
                    packageMap.put(pkgName, pkgNode);
                    roots.add(pkgNode);
                }
                classNode.depth = pkgNode.depth + 1;
                for (DexTreeNode snip : classNode.children) snip.depth = classNode.depth + 1;
                pkgNode.addChild(classNode);
            }
        }
        return roots;
    }

    private boolean checkMatch(String text, String query, DexSearchOptions options, Pattern pattern) {
        String trimmed = text.trim();
        
        if (options.searchSmali) {
             return checkMatchLogic(text, query, options.exactMatch, options.includeFragments, options.matchCase, pattern);
        }

        if (options.searchClasses) {
            if (trimmed.startsWith(".class") || !trimmed.startsWith(".")) {
                 return checkMatchLogic(text, query, options.exactMatch, options.includeFragments, options.matchCase, pattern);
            }
            return false;
        }

        if (options.searchMethods && trimmed.startsWith(".method")) {
             return checkMatchLogic(text, query, options.exactMatch, options.includeFragments, options.matchCase, pattern);
        }

        if (options.searchFields && trimmed.startsWith(".field")) {
             return checkMatchLogic(text, query, options.exactMatch, options.includeFragments, options.matchCase, pattern);
        }

        if (options.searchStrings) {
            int quoteStart = text.indexOf('\"');
            int quoteEnd = text.lastIndexOf('\"');
            if (quoteStart != -1 && quoteEnd > quoteStart) {
                String quotedContent = text.substring(quoteStart + 1, quoteEnd);
                return checkMatchLogic(quotedContent, query, options.exactMatch, options.includeFragments, options.matchCase, pattern);
            }
        }

        return false;
    }

    private boolean checkMatchLogic(String text, String query, boolean exact, boolean inFragments, boolean matchCase, Pattern pattern) {
        if (pattern != null) return pattern.matcher(text).find();
        
        if (exact) {
            if (inFragments) {
                Pattern p = Pattern.compile("\\b" + Pattern.quote(query) + "\\b", matchCase ? 0 : Pattern.CASE_INSENSITIVE);
                return p.matcher(text).find();
            } else {
                String trimmed = text.trim();
                if (matchCase) return trimmed.equals(query);
                return trimmed.equalsIgnoreCase(query);
            }
        }
        
        if (matchCase) return text.contains(query);
        return text.toLowerCase().contains(query.toLowerCase());
    }

    private String decompile(ClassDef classDef) throws Exception {
        StringWriter stringWriter = new StringWriter();
        BaksmaliWriter baksmaliWriter = new BaksmaliWriter(stringWriter);
        new ClassDefinition(new BaksmaliOptions(), classDef).writeTo(baksmaliWriter);
        baksmaliWriter.close();
        return stringWriter.toString();
    }
}
