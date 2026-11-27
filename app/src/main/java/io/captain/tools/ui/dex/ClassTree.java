package io.captain.tools.ui.dex;

import android.annotation.SuppressLint;

import androidx.annotation.NonNull;

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition;
import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.Annotation;
import com.android.tools.smali.dexlib2.iface.AnnotationElement;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.Field;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.reference.Reference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.iface.value.AnnotationEncodedValue;
import com.android.tools.smali.dexlib2.iface.value.ArrayEncodedValue;
import com.android.tools.smali.dexlib2.iface.value.EncodedValue;
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue;
import com.android.tools.smali.smali.SmaliOptions;
import com.android.tools.smali.smali2.Smali;
import com.android.tools.smali.dexlib2.util.DexUtil;
import com.android.tools.smali.dexlib2.writer.builder.DexBuilder;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.google.common.collect.ImmutableList;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.Stack;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.captain.tools.ui.dex.DexEliteEditorActivity;
import io.captain.tools.ui.dex.TreeNode;
import io.captain.tools.ui.dex.utils.FileUtil;

public class ClassTree {

    private String DELETED_CLASSES_JSON;
    private String EDITED_CLASSES_JSON;
    private final String workDir;
    private final Map<String, java.util.HashSet<String>> editedClassMap = new HashMap<>();
    private final Map<String, String> pendingSmaliMap = new HashMap<>();
    public Tree tree;
    public HashMap<String, ClassDef> classMap;
    public List<DexBackedDexFile> dexFiles;
    public DexBackedDexFile dexFile;
    public String Path;
    public ClassDef curClassDef;
    public int dep;
    public Stack<String> path;
    public String curFile;
    public final List<ClassDef> classDefList = new ArrayList<ClassDef>();
    public List<String> paths;
    public int dexVersion;
    public Map<String, List<String>> dexClassMap = new LinkedHashMap<>();
    byte[] data;
    byte[] input;

    private Map<String, java.util.HashSet<String>> deletedClassJson = new HashMap<>();
    public final Map<String, String> typeToDexMap = new HashMap<>();
    private final Map<String, String> buildMap = new HashMap<>();
    private final Map<String, String> fileNameToOriginalPathMap = new HashMap<>();

    public Map<String, String> getBuildMap() {
        return buildMap;
    }

    public static class CompilationOptions {
        public String dexVersion = "Keep the same";
        public boolean removeAllDebug = false;
        public boolean removeDebugSource = false;
        public boolean removeDebugLine = false;
        public boolean removeDebugParam = false;
        public boolean removeDebugPrologue = false;
        public boolean removeDebugLocal = false;
    }

    private CompilationOptions compilationOptions = new CompilationOptions();

    public void setCompilationOptions(CompilationOptions options) {
        this.compilationOptions = options;
    }

    public ClassTree(List<String> mPaths, String cacheDir) throws Exception {
        this.paths = mPaths;
        this.workDir = cacheDir;
        initPaths();
        initMultiDex();
        loadDeletedClasses();
    }

    private void initPaths() {
        File dir = new File(workDir);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        DELETED_CLASSES_JSON = new File(dir, "deletedclasses.json").getAbsolutePath();
        EDITED_CLASSES_JSON = new File(dir, "editedclasses.json").getAbsolutePath();
    }

    private Map<String, byte[]> readAllCompositeEntriesBatch(List<String> paths) {
        Map<String, byte[]> result = new HashMap<>();
        Map<String, List<String>> zipToEntries = new HashMap<>();

        for (String p : paths) {
            if (p.contains("!")) {
                String[] parts = p.split("!", 2);
                zipToEntries.computeIfAbsent(parts[0], k -> new ArrayList<>()).add(parts[1]);
            }
        }

        for (Map.Entry<String, List<String>> entry : zipToEntries.entrySet()) {
            String zipPath = entry.getKey();
            List<String> targetEntries = entry.getValue();
            File zipFile = new File(zipPath);
            if (!zipFile.exists()) continue;

            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(zipFile)) {
                for (String entryName : targetEntries) {
                    java.util.zip.ZipEntry ze = zip.getEntry(entryName);
                    if (ze != null) {
                        int size = (int) ze.getSize();
                        byte[] bytes;
                        if (size > 0) {
                            bytes = new byte[size];
                            try (InputStream is = zip.getInputStream(ze)) {
                                int offset = 0;
                                while (offset < size) {
                                    int read = is.read(bytes, offset, size - offset);
                                    if (read == -1) break;
                                    offset += read;
                                }
                            }
                        } else {
                            ByteArrayOutputStream bos = new ByteArrayOutputStream();
                            byte[] buf = new byte[16384];
                            try (InputStream is = zip.getInputStream(ze)) {
                                int n;
                                while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                            }
                            bytes = bos.toByteArray();
                        }
                        result.put(zipPath + "!" + entryName, bytes);
                    }
                }
            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("Failed single-pass zip batch extraction: " + zipPath, e);
            }
        }
        return result;
    }

    private void initMultiDex() throws Exception {
        long startTime = System.currentTimeMillis();
        long ioTime = 0;
        long parseTime = 0;
        long mapTime = 0;

        dexFiles = new ArrayList<>();
        classDefList.clear();
        typeToDexMap.clear();
        if (classMap == null) {
            classMap = new HashMap<>();
        } else {
            classMap.clear();
        }

        long tBatch0 = System.currentTimeMillis();
        Map<String, byte[]> batchData = readAllCompositeEntriesBatch(paths);
        ioTime += (System.currentTimeMillis() - tBatch0);

        for (int i = 0; i < paths.size(); i++) {
            String path = paths.get(i);
            byte[] read = batchData.get(path);
            if (read == null) {
                long t0 = System.currentTimeMillis();
                read = read(path);
                ioTime += (System.currentTimeMillis() - t0);
            }

            long t1 = System.currentTimeMillis();
            int verifyDexHeader = DexUtil.verifyDexHeader(read, 0);
            this.dexVersion = verifyDexHeader;
            DexBackedDexFile file = new DexBackedDexFile(Opcodes.forDexVersion(verifyDexHeader), read);

            dexFiles.add(file);
            
            long t2 = System.currentTimeMillis();
            List<String> classNames = new ArrayList<>();
            String fileName = path.contains("!") ? path.substring(path.lastIndexOf("!") + 1) : new File(path).getName();
            fileNameToOriginalPathMap.put(fileName, path);
            for (ClassDef classDef : file.getClasses()) {
                classDefList.add(classDef);
                String type = classDef.getType();
                typeToDexMap.put(type, fileName);
                
                String typeName = type.substring(1, type.length() - 1);
                if (!isClassDeleted(typeName)) {
                    classMap.put(typeName, classDef);
                }
                classNames.add(type);
            }
            dexClassMap.put(fileName, classNames);
            mapTime += (System.currentTimeMillis() - t2);
        }

        io.captain.tools.util.ZLog.i("⏱️ [DEX BENCHMARK] Total DEX Init: " + (System.currentTimeMillis() - startTime) + "ms " +
               "(File I/O: " + ioTime + "ms, Header Parsing: " + parseTime + "ms, ClassMap Populating: " + mapTime + "ms)");
    }

    private void loadDeletedClasses() {
        try {
            File file = new File(DELETED_CLASSES_JSON);
            if (file.exists()) {
                String json = new String(read(DELETED_CLASSES_JSON));
                Map<String, List<String>> loaded = new Gson().fromJson(json, new TypeToken<Map<String, List<String>>>() {}.getType());
                deletedClassJson.clear();
                for (Entry<String, List<String>> entry : loaded.entrySet()) {
                    deletedClassJson.put(entry.getKey(), new HashSet<>(entry.getValue()));
                }
            } else {
                deletedClassJson = new HashMap<>();
            }
        } catch (Exception e) {
            deletedClassJson = new HashMap<>();
        }
    }

    private void saveDeletedClasses() {
        try {
            File file = new File(DELETED_CLASSES_JSON);
            if (file.exists()) {
                file.delete();
            }

            Gson gson = new GsonBuilder().create();
            Map<String, List<String>> toSave = new HashMap<>();
            for (Entry<String, HashSet<String>> entry : deletedClassJson.entrySet()) {
                toSave.put(entry.getKey(), new ArrayList<>(entry.getValue()));
            }
            String json = gson.toJson(toSave);
            FileWriter writer = new FileWriter(DELETED_CLASSES_JSON);
            writer.write(json);
            writer.close();
        } catch (IOException e) {
            io.captain.tools.util.ZLog.e("ClassTree: Failed saving deleted classes json", e);
        }
    }

    private boolean isClassDeleted(String type) {
        String fileName = typeToDexMap.get("L" + type + ";");
        if (fileName != null) {
            java.util.HashSet<String> deleted = deletedClassJson.get(fileName);
            return deleted != null && deleted.contains(type);
        }
        return false;
    }

    public void removeClasses(List<String> classNames) {
        if (classNames == null || classNames.isEmpty()) return;

        List<String> folderPrefixes = new ArrayList<String>();
        Set<String> individualClasses = new HashSet<String>();

        for (String name : classNames) {
            if (name.endsWith("/")) {
                folderPrefixes.add(name);
            } else {
                individualClasses.add(name);
            }
        }

        if (!folderPrefixes.isEmpty()) {
            Iterator<Map.Entry<String, ClassDef>> it = classMap.entrySet().iterator();
            while (it.hasNext()) {
                String className = it.next().getKey();
                if (shouldRemove(className, individualClasses, folderPrefixes)) {
                    recordRemovedClass(className);
                    it.remove();
                    pendingSmaliMap.remove(className);
                    unrecordEditedClass(className);
                }
            }

            for (HashSet<String> set : editedClassMap.values()) {
                Iterator<String> setIt = set.iterator();
                while (setIt.hasNext()) {
                    if (shouldRemove(setIt.next(), individualClasses, folderPrefixes)) {
                        setIt.remove();
                    }
                }
            }

            Iterator<String> pendingIt = pendingSmaliMap.keySet().iterator();
            while (pendingIt.hasNext()) {
                if (shouldRemove(pendingIt.next(), individualClasses, folderPrefixes)) {
                    pendingIt.remove();
                }
            }
        } else {
            for (String name : individualClasses) {
                if (classMap.remove(name) != null) {
                    recordRemovedClass(name);
                }
                pendingSmaliMap.remove(name);
                unrecordEditedClass(name);
            }
        }

        tree = new Tree(classMap);
        saveDeletedClasses();
    }

    private boolean shouldRemove(String className, Set<String> individualClasses, List<String> folderPrefixes) {
        if (individualClasses.contains(className)) return true;
        for (String prefix : folderPrefixes) {
            if (className.startsWith(prefix)) return true;
        }
        return false;
    }

    public void removeClass(String className) {
        removeClasses(ImmutableList.of(className));
    }

    private void recordRemovedClass(String type) {
        String fileName = typeToDexMap.get("L" + type + ";");
        if (fileName != null) {
            HashSet<String> deleted = deletedClassJson.get(fileName);
            if (deleted == null) {
                deleted = new HashSet<>();
                deletedClassJson.put(fileName, deleted);
            }
            deleted.add(type);
        }
    }

    public void saveSmali(String type, String smali) {
        pendingSmaliMap.put(type, smali);
        recordEditedClass(type);
        DexEliteEditorActivity.isChanged = true;
        DexEliteEditorActivity.isSaved = false;
    }

    public void saveClassDef(ClassDef classDef) {
        String type = classDef.getType().substring(1, classDef.getType().length() - 1);
        pendingSmaliMap.remove(type);

        classMap.put(type, classDef);

        for (int i = 0; i < classDefList.size(); i++) {
            ClassDef existingDef = classDefList.get(i);
            String existingType = existingDef.getType().substring(1, existingDef.getType().length() - 1);
            if (existingType.equals(type)) {
                classDefList.set(i, classDef);
                break;
            }
        }

        recordEditedClass(type);
        DexEliteEditorActivity.isChanged = true;
        DexEliteEditorActivity.isSaved = false;
    }

    public String getSmaliByType(ClassDef classDef) throws Exception {
        String type = classDef.getType();
        String typeKey = type.substring(1, type.length() - 1);
        String smali;
        
        if (pendingSmaliMap.containsKey(typeKey)) {
            smali = pendingSmaliMap.get(typeKey);
        } else {
            smali = getPureSmaliFromClassDef(classDef);
        }

        if (smali != null && smali.trim().startsWith("# ")) {
            smali = smali.replaceFirst("(?s)^#.*?\\n\\n", "");
        }

        String dexFileName = findDexFileNameForClass(classDef);
        return "# " + dexFileName + "\n\n" + smali;
    }

    public String getPureSmaliFromClassDef(ClassDef classDef) throws Exception {
        StringWriter stringWriter = new StringWriter();
        BaksmaliWriter baksmaliWriter = new BaksmaliWriter(stringWriter);
        new ClassDefinition(new BaksmaliOptions(), classDef).writeTo(baksmaliWriter);
        baksmaliWriter.close();
        return stringWriter.toString();
    }

    public String findDexFileNameForClass(ClassDef classDef) {
        String fileName = typeToDexMap.get(classDef.getType());
        if (fileName != null) {
            return fileName;
        }
        return "unknown.dex";
    }

    private void recordEditedClass(String type) {
        String fileName = typeToDexMap.get("L" + type + ";");
        if (fileName != null) {
            java.util.HashSet<String> edited = editedClassMap.get(fileName);
            if (edited == null) {
                edited = new java.util.HashSet<>();
                editedClassMap.put(fileName, edited);
            }
            edited.add(type);
        }
    }

    private void unrecordEditedClass(String type) {
        String fileName = typeToDexMap.get("L" + type + ";");
        if (fileName != null) {
            HashSet<String> edited = editedClassMap.get(fileName);
            if (edited != null) {
                edited.remove(type);
            }
        }
    }

    @SuppressLint("SdCardPath")
    public void saveAllDexFiles(DexSaveProgress dexSaveProgress) throws Exception {
        if (dexClassMap == null || dexClassMap.isEmpty()) return;

        int total = dexClassMap.size();
        int current = 1;

        int targetDexVersion = this.dexVersion;
        if (!compilationOptions.dexVersion.equals("Keep the same")) {
            try {
                targetDexVersion = Integer.parseInt(compilationOptions.dexVersion);
            } catch (Exception ignored) {}
        }

        final int finalTargetDexVersion = targetDexVersion;
        Opcodes opcodes = Opcodes.forDexVersion(targetDexVersion);

        boolean forceCompileAll = compilationOptions.removeAllDebug || compilationOptions.removeDebugSource || 
                                 compilationOptions.removeDebugLine || compilationOptions.removeDebugParam || 
                                 compilationOptions.removeDebugPrologue || compilationOptions.removeDebugLocal ||
                                 !compilationOptions.dexVersion.equals("Keep the same");

        int numThreads = Runtime.getRuntime().availableProcessors();

        for (Entry<String, List<String>> entry : dexClassMap.entrySet()) {
            String fileName = entry.getKey();
            dexSaveProgress.onTitle(fileName + " (" + current + "/" + total + ")");

            boolean isTouched = forceCompileAll || deletedClassJson.containsKey(fileName) || editedClassMap.containsKey(fileName);
            if (!isTouched) {
                current++;
                continue;
            }

            DexBuilder dexBuilder = new DexBuilder(opcodes);
            dexBuilder.setIgnoreMethodAndFieldError(true);

            List<String> classNames = entry.getValue();
            int classCount = classNames.size();
            AtomicInteger processed = new AtomicInteger(0);
            ExecutorService executor = Executors.newFixedThreadPool(numThreads);
            
            final Exception[] threadException = {null};

            for (String rawType : classNames) {
                if (threadException[0] != null) break;
                
                executor.execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            final String type = rawType.substring(1, rawType.length() - 1);

                            if (deletedClassJson.containsKey(fileName) && Objects.requireNonNull(deletedClassJson.get(fileName)).contains(type)) {
                                int p = processed.incrementAndGet();
                                if (p % 100 == 0 || p == classCount) {
                                    dexSaveProgress.onProgress(p, classCount);
                                }
                                return;
                            }

                            if (pendingSmaliMap.containsKey(type)) {
                                if (processed.get() % 50 == 0) {
                                    dexSaveProgress.onMessage("Assembling " + type + "...");
                                }
                                
                                try {
                                    final ClassDef assembledDef = Smali.assemble(pendingSmaliMap.get(type), new SmaliOptions(), finalTargetDexVersion);
                                    synchronized (Collections.unmodifiableMap(classMap)) {
                                        classMap.put(type, assembledDef);
                                    }
                                    synchronized (pendingSmaliMap) {
                                        pendingSmaliMap.remove(type);
                                    }
                                    
                                    synchronized (classDefList) {
                                        for (int j = 0; j < classDefList.size(); j++) {
                                            if (classDefList.get(j).getType().equals(rawType)) {
                                                classDefList.set(j, assembledDef);
                                                break;
                                            }
                                        }
                                    }
                                } catch (final Exception e) {
                                    synchronized (threadException) {
                                        threadException[0] = new Exception("COMPILE_ERROR:" + type + ":" + e.getMessage()); }
                                }
                            }

                            if (threadException[0] != null) return;

                            final ClassDef classDef;
                            synchronized (Collections.unmodifiableMap(classMap)) {
                                classDef = classMap.get(type);
                            }
                            
                            if (classDef != null) {
                                ClassDef strippedDef = classDef;
                                if (compilationOptions.removeAllDebug || compilationOptions.removeDebugSource || 
                                    compilationOptions.removeDebugLine || compilationOptions.removeDebugParam || 
                                    compilationOptions.removeDebugPrologue || compilationOptions.removeDebugLocal) {
                                    strippedDef = new DebugInfoStripper(classDef, compilationOptions);
                                }
                                
                                dexBuilder.internClassDef(strippedDef);
                            }
                            
                            int p = processed.incrementAndGet();
                            dexSaveProgress.onMessage("Compiling...");
                            if (p % 100 == 0 || p == classCount) {
                                dexSaveProgress.onProgress(p, classCount);
                            }
                        } catch (final Exception e) {
                            synchronized (threadException) { threadException[0] = e; }
                        }
                    }
                });
            }

            executor.shutdown();
            executor.awaitTermination(1, TimeUnit.HOURS);
            
            if (threadException[0] != null) {
                throw threadException[0];
            }

            dexSaveProgress.onMessage("Writing file...");
            try {
                MemoryDataStore memoryDataStore = new MemoryDataStore(classCount * 512); 
                dexBuilder.writeTo(memoryDataStore);
                byte[] result = Arrays.copyOf(memoryDataStore.getBuffer(), memoryDataStore.getSize());

                String originalPath = fileNameToOriginalPathMap.get(fileName);
                if (originalPath != null && originalPath.contains("!")) {
                    // APK Entry: Save to temp and record in buildMap
                    File tempFile = File.createTempFile("elite_dex_", ".dex", new File(workDir));
                    try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                        fos.write(result);
                    }
                    buildMap.put(originalPath, tempFile.getAbsolutePath());
                } else {
                    // Normal File: Overwrite with backup
                    String outputDir;
                    String firstPath = paths.get(0);
                    if (firstPath != null) {
                        if (firstPath.contains("!")) {
                            outputDir = new File(firstPath.split("!", 2)[0]).getParent();
                        } else {
                            outputDir = new File(firstPath).getParent();
                        }
                    } else {
                        outputDir = "/sdcard";
                    }
                    if (outputDir == null) outputDir = "/sdcard";
                    
                    File outFile = new File(outputDir, fileName);
                    File bakFile = new File(outFile.getAbsolutePath() + ".bak");

                    if (outFile.exists()) {
                        FileUtil.copyFile(outFile.getAbsolutePath(), bakFile.getAbsolutePath());
                        outFile.delete();
                    }

                    try (FileOutputStream fos = new FileOutputStream(outFile)) {
                        fos.write(result);
                    }
                }
                data = result;
            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("ClassTree: Error processing dex bytes", e);
            }

            current++;
        }

        DexEliteEditorActivity.isChanged = false;
        DexEliteEditorActivity.isSaved = true;
    }

    public List<TreeNode> buildFullTree() {
        Set<String> topDirs = new HashSet<>();
        List<TreeNode> topClassNodes = new ArrayList<>();

        if (classMap != null) {
            for (String type : classMap.keySet()) {
                int slashIdx = type.indexOf('/');
                if (slashIdx != -1) {
                    String dirName = type.substring(0, slashIdx);
                    topDirs.add(dirName);
                } else {
                    TreeNode classNode = new TreeNode(type, type, 0, false);
                    topClassNodes.add(classNode);
                }
            }
        }

        List<TreeNode> roots = new ArrayList<>();
        for (String dirName : topDirs) {
            TreeNode dirNode = new TreeNode(dirName, dirName, 0, true);
            roots.add(dirNode);
        }

        roots.addAll(topClassNodes);
        sortNodes(roots);
        return roots;
    }

    public void populateChildren(TreeNode parent) {
        if (parent == null || !parent.isDirectory() || parent.getChildren() == null || !parent.getChildren().isEmpty()) {
            return;
        }

        String parentPath = parent.getFullName();
        String prefix = parentPath.isEmpty() ? "" : parentPath + "/";
        int prefixLen = prefix.length();

        Set<String> immediateDirs = new HashSet<>();
        List<TreeNode> immediateClassNodes = new ArrayList<>();

        if (classMap != null) {
            for (String type : classMap.keySet()) {
                if (type.startsWith(prefix)) {
                    String sub = type.substring(prefixLen);
                    int slashIdx = sub.indexOf('/');
                    if (slashIdx != -1) {
                        String dirName = sub.substring(0, slashIdx);
                        immediateDirs.add(dirName);
                    } else {
                        TreeNode classNode = new TreeNode(sub, type, parent.getDepth() + 1, false);
                        classNode.setParent(parent);
                        immediateClassNodes.add(classNode);
                    }
                }
            }
        }

        List<TreeNode> childNodes = new ArrayList<>();
        for (String dirName : immediateDirs) {
            String dirPath = prefix + dirName;
            TreeNode dirNode = new TreeNode(dirName, dirPath, parent.getDepth() + 1, true);
            dirNode.setParent(parent);
            childNodes.add(dirNode);
        }

        childNodes.addAll(immediateClassNodes);
        sortNodes(childNodes);
        parent.setChildren(childNodes);
    }

    public TreeNode populatePathToClass(List<TreeNode> roots, String className) {
        if (className == null || className.isEmpty()) return null;

        String[] parts = className.split("/");
        List<TreeNode> currentLevel = roots;
        TreeNode currentParent = null;
        String currentPath = "";

        for (int i = 0; i < parts.length; i++) {
            currentPath = currentPath.isEmpty() ? parts[i] : currentPath + "/" + parts[i];
            boolean isLast = (i == parts.length - 1);

            TreeNode matchedNode = null;
            if (currentLevel != null) {
                for (TreeNode node : currentLevel) {
                    if (node.getFullName().equals(currentPath)) {
                        matchedNode = node;
                        break;
                    }
                }
            }

            if (matchedNode == null) {
                if (currentParent != null) {
                    populateChildren(currentParent);
                    if (currentParent.getChildren() != null) {
                        for (TreeNode node : currentParent.getChildren()) {
                            if (node.getFullName().equals(currentPath)) {
                                matchedNode = node;
                                break;
                            }
                        }
                    }
                }
            }

            if (matchedNode == null) {
                matchedNode = new TreeNode(parts[i], currentPath, i, !isLast);
                matchedNode.setParent(currentParent);
                if (currentParent != null) {
                    currentParent.addChild(matchedNode);
                } else if (roots != null) {
                    roots.add(matchedNode);
                }
            }

            if (!isLast && matchedNode.isDirectory()) {
                populateChildren(matchedNode);
                currentLevel = matchedNode.getChildren();
                currentParent = matchedNode;
            } else {
                return matchedNode;
            }
        }
        return currentParent;
    }

    public Map<String, String> getPendingSmaliMap() {
        return pendingSmaliMap;
    }

    public List<TreeNode> buildEditedFullTree() {
        Map<String, TreeNode> allNodes = new HashMap<>();
        List<TreeNode> roots = new ArrayList<>();

        List<String> editedClasses = new ArrayList<>();
        for (java.util.HashSet<String> classes : editedClassMap.values()) {
            editedClasses.addAll(classes);
        }
        Collections.sort(editedClasses);

        for (String type : editedClasses) {
            TreeNode parent = null;
            int depth = 0;
            int start = 0;
            int len = type.length();

            while (start < len) {
                int nextSlash = type.indexOf('/', start);
                boolean isLast = (nextSlash == -1);
                int end = isLast ? len : nextSlash;

                String part = type.substring(start, end);
                String pathStr = type.substring(0, end);

                TreeNode node = allNodes.get(pathStr);
                if (node == null) {
                    node = new TreeNode(part, pathStr, depth, !isLast);
                    allNodes.put(pathStr, node);
                    if (parent == null) {
                        roots.add(node);
                    } else {
                        parent.addChild(node);
                    }
                } else if (!isLast) {
                    node.setDirectory(true);
                }

                parent = node;
                depth++;
                if (isLast) break;
                start = nextSlash + 1;
            }
        }
        sortNodes(roots);
        compactTree(roots);
        return roots;
    }

    private void sortNodes(List<TreeNode> nodes) {
        nodes.sort(new Comparator<TreeNode>() {
            @Override
            public int compare(TreeNode a, TreeNode b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1;
                }
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (TreeNode node : nodes) {
            if (!node.getChildren().isEmpty()) {
                sortNodes(node.getChildren());
            }
        }
    }

    private void compactTree(List<TreeNode> nodes) {
        for (TreeNode node : nodes) {
            if (node.isDirectory()) {
                List<TreeNode> children = node.getChildren();
                while (children.size() == 1 && children.get(0).isDirectory()) {
                    TreeNode singleChild = children.get(0);
                    node.setName(node.getName() + "." + singleChild.getName());
                    node.setFullName(singleChild.getFullName());
                    node.setChildren(singleChild.getChildren());
                    children = node.getChildren();
                }
                compactTree(children);
            }
        }
    }

    public void clear() {
        if (classMap != null) classMap.clear();
        if (pendingSmaliMap != null) pendingSmaliMap.clear();
        if (editedClassMap != null) editedClassMap.clear();
        if (deletedClassJson != null) deletedClassJson.clear();
        if (buildMap != null) buildMap.clear();
        if (dexClassMap != null) dexClassMap.clear();
        if (classDefList != null) classDefList.clear();
        if (fileNameToOriginalPathMap != null) fileNameToOriginalPathMap.clear();
        if (typeToDexMap != null) typeToDexMap.clear();
    }

    public void clearAll() {
        if (classMap != null) classMap.clear();
        classMap = null;
        path = null;
        dexFile = null;
        curClassDef = null;
        tree = null;
        curFile = null;
        
        if (workDir != null) {
            deleteRecursive(new File(workDir));
        }
        
        System.gc();
    }

    private void deleteRecursive(File fileOrDirectory) {
        if (fileOrDirectory.isDirectory()) {
            File[] files = fileOrDirectory.listFiles();
            if (files != null) {
                for (File child : files) {
                    deleteRecursive(child);
                }
            }
        }
        fileOrDirectory.delete();
    }

    public byte[] read(String fileName) throws IOException {
        if (fileName.contains("!")) {
            String[] parts = fileName.split("!", 2);
            String zipPath = parts[0];
            String entryName = parts[1];
            try (net.lingala.zip4j.ZipFile zipFile = new net.lingala.zip4j.ZipFile(zipPath)) {
                net.lingala.zip4j.model.FileHeader entry = zipFile.getFileHeader(entryName);
                if (entry != null) {
                    int size = (int) entry.getUncompressedSize();
                    ByteArrayOutputStream bos = size > 0 ? new ByteArrayOutputStream(size) : new ByteArrayOutputStream();
                    try (InputStream is = zipFile.getInputStream(entry)) {
                        byte[] buffer = new byte[16384];
                        int n;
                        while ((n = is.read(buffer)) != -1) {
                            bos.write(buffer, 0, n);
                        }
                        return bos.toByteArray();
                    }
                }
            } catch (Exception e) {
                throw new IOException("Failed to read internal entry: " + entryName, e);
            }
        }

        File file = new File(fileName);
        if (!file.exists()) {
            throw new FileNotFoundException("File not found: " + fileName);
        }
        int len = (int) file.length();
        byte[] bytes = new byte[len];
        try (FileInputStream fis = new FileInputStream(file)) {
            int offset = 0;
            while (offset < len) {
                int read = fis.read(bytes, offset, len - offset);
                if (read == -1) break;
                offset += read;
            }
        }
        return bytes;
    }

    public void saveFile(byte[] bfile, String filePath) throws Exception {
        File file = new File(filePath);
        File dir = file.getParentFile();
        if (dir != null && !dir.exists()) {
            dir.mkdirs();
        }

        FileOutputStream fos = new FileOutputStream(file);
        BufferedOutputStream bos = new BufferedOutputStream(fos);
        bos.write(bfile);
        bos.close();
    }

    public int getOpenedDexVersion() {
        return this.dexVersion;
    }

    public List<String> getAllStrings() {
        HashSet<String> allStrings = new HashSet<>();
        
        synchronized (Collections.unmodifiableMap(classMap)) {
            for (ClassDef classDef : classMap.values()) {
                for (Field field : classDef.getFields()) {
                    EncodedValue initialValue = field.getInitialValue();
                    if (initialValue instanceof StringEncodedValue) {
                        allStrings.add(((StringEncodedValue) initialValue).getValue());
                    }
                }
                
                for (Method method : classDef.getMethods()) {
                    MethodImplementation impl = method.getImplementation();
                    if (impl != null) {
                        for (Instruction inst : impl.getInstructions()) {
                            if (inst instanceof ReferenceInstruction) {
                                Reference ref = ((ReferenceInstruction) inst).getReference();
                                if (ref instanceof StringReference) {
                                    allStrings.add(((StringReference) ref).getString());
                                }
                            }
                        }
                    }
                }
                
                collectStringsFromAnnotations(classDef.getAnnotations(), allStrings);
            }
        }
        
        List<String> result = new ArrayList<>(allStrings);
        Collections.sort(result);
        return result;
    }

    private void collectStringsFromAnnotations(Set<? extends Annotation> annotations, Set<String> allStrings) {
        if (annotations == null) return;
        for (Annotation annotation : annotations) {
            for (AnnotationElement element : annotation.getElements()) {
                collectStringsFromEncodedValue(element.getValue(), allStrings);
            }
        }
    }

    private void collectStringsFromEncodedValue(EncodedValue value, Set<String> allStrings) {
        if (value instanceof StringEncodedValue) {
            allStrings.add(((StringEncodedValue) value).getValue());
        } else if (value instanceof AnnotationEncodedValue) {
            for (AnnotationElement element : ((AnnotationEncodedValue) value).getElements()) {
                collectStringsFromEncodedValue(element.getValue(), allStrings);
            }
        } else if (value instanceof ArrayEncodedValue) {
            for (EncodedValue subValue : ((ArrayEncodedValue) value).getValue()) {
                collectStringsFromEncodedValue(subValue, allStrings);
            }
        }
    }

    public interface DexSaveProgress {
        void onProgress(int progress, int total);

        void onMessage(String name);

        void onTitle(String title);
    }

    public class Tree {
        private final List<Map<String, String>> node;
        private final Comparator<String> sortByType = new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                if (isDirectory(a) && !isDirectory(b)) return -1;
                if (!isDirectory(a) && isDirectory(b)) return 1;
                return a.toLowerCase().compareTo(b.toLowerCase());
            }
        };

        @SuppressLint("SuspiciousIndentation")
        public Tree(HashMap<String, ClassDef> classMap) {
            if (path == null) {
                path = new Stack<>();
                dep = 0;
            }
            Set<String> names = classMap.keySet();
            node = new ArrayList<>();

            for (String name : names) {
                String[] token = name.split("/");
                String tmp = "";
                for (int i = 0; i < token.length; i++) {
                    String value = token[i];
                    if (i >= node.size()) node.add(new HashMap<>());
                    Map<String, String> map = node.get(i);
                    if (classMap.containsKey(tmp + value) && i + 1 == token.length)
                        map.put(tmp + value, tmp);
                    else
                        map.put(tmp + value + "/", tmp);
                    tmp += value + "/";
                }
            }
        }

        public ArrayList<String> list(String parent) {
            ArrayList<String> str = new ArrayList<>();
            while (dep >= 0 && node.size() > 0) {
                Map<String, String> map = node.get(dep);
                if (map != null) {
                    for (String key : map.keySet()) {
                        if (parent.equals(map.get(key))) {
                            int index = key.endsWith("/") ? key.lastIndexOf("/", key.length() - 2) : key.lastIndexOf("/");
                            str.add(index != -1 ? key.substring(index + 1) : key);
                        }
                    }
                    break;
                }
                pop();
            }
            str.sort(sortByType);
            return str;
        }

        public ArrayList<String> list() {
            return list(getCurPath());
        }

        private void push(String name) {
            dep++;
            path.push(name);
        }

        private String pop() {
            if (dep > 0) {
                dep--;
                return path.pop();
            }
            return null;
        }

        public String getCurPath() {
            return join(path, "/");
        }

        public boolean isDirectory(String name) {
            return name.endsWith("/");
        }

        private String join(Stack<String> stack, String d) {
            StringBuilder sb = new StringBuilder();
            for (String s : stack) sb.append(s);
            return sb.toString();
        }
    }

    private class DebugInfoStripper implements com.android.tools.smali.dexlib2.iface.ClassDef {
        private final ClassDef delegate;
        private final CompilationOptions options;

        public DebugInfoStripper(ClassDef delegate, CompilationOptions options) {
            this.delegate = delegate;
            this.options = options;
        }

        @Override @javax.annotation.Nonnull public String getType() { return delegate.getType(); }
        @Override public int getAccessFlags() { return delegate.getAccessFlags(); }
        @Override @javax.annotation.Nullable public String getSuperclass() { return delegate.getSuperclass(); }
        @Override @javax.annotation.Nonnull public List<String> getInterfaces() { return delegate.getInterfaces(); }
        @Override @javax.annotation.Nullable public String getSourceFile() { return options.removeDebugSource || options.removeAllDebug ? null : delegate.getSourceFile(); }
        @Override @javax.annotation.Nonnull public Set<? extends com.android.tools.smali.dexlib2.iface.Annotation> getAnnotations() { return delegate.getAnnotations(); }
        @Override @javax.annotation.Nonnull public Iterable<? extends com.android.tools.smali.dexlib2.iface.Field> getStaticFields() { return delegate.getStaticFields(); }
        @Override @javax.annotation.Nonnull public Iterable<? extends com.android.tools.smali.dexlib2.iface.Field> getInstanceFields() { return delegate.getInstanceFields(); }
        @Override @javax.annotation.Nonnull public Iterable<? extends com.android.tools.smali.dexlib2.iface.Field> getFields() { return delegate.getFields(); }

        @Override @javax.annotation.Nonnull public Iterable<? extends com.android.tools.smali.dexlib2.iface.Method> getDirectMethods() {
            return wrapMethods(delegate.getDirectMethods());
        }

        @Override @javax.annotation.Nonnull public Iterable<? extends com.android.tools.smali.dexlib2.iface.Method> getVirtualMethods() {
            return wrapMethods(delegate.getVirtualMethods());
        }

        @Override @javax.annotation.Nonnull public Iterable<? extends com.android.tools.smali.dexlib2.iface.Method> getMethods() {
            return wrapMethods(delegate.getMethods());
        }

        @Override public int compareTo(@javax.annotation.Nonnull CharSequence o) { return delegate.compareTo(o); }
        @Override public void validateReference() throws com.android.tools.smali.dexlib2.iface.reference.Reference.InvalidReferenceException { delegate.validateReference(); }
        @Override public int length() { return delegate.length(); }
        @Override public char charAt(int index) { return delegate.charAt(index); }
        @NonNull
        @Override public CharSequence subSequence(int start, int end) { return delegate.subSequence(start, end); }
        @Override @javax.annotation.Nonnull public String toString() { return delegate.toString(); }

        private Iterable<? extends com.android.tools.smali.dexlib2.iface.Method> wrapMethods(Iterable<? extends com.android.tools.smali.dexlib2.iface.Method> methods) {
            List<com.android.tools.smali.dexlib2.iface.Method> wrapped = new ArrayList<>();
            for (com.android.tools.smali.dexlib2.iface.Method method : methods) {
                wrapped.add(new MethodStripper(method, options));
            }
            return wrapped;
        }
    }

    private class MethodStripper implements com.android.tools.smali.dexlib2.iface.Method {
        private final com.android.tools.smali.dexlib2.iface.Method delegate;
        private final CompilationOptions options;

        public MethodStripper(com.android.tools.smali.dexlib2.iface.Method delegate, CompilationOptions options) {
            this.delegate = delegate;
            this.options = options;
        }

        @Override @javax.annotation.Nonnull public String getDefiningClass() { return delegate.getDefiningClass(); }
        @Override @javax.annotation.Nonnull public String getName() { return delegate.getName(); }
        @Override @javax.annotation.Nonnull public List<? extends com.android.tools.smali.dexlib2.iface.MethodParameter> getParameters() {
            if (options.removeDebugParam || options.removeAllDebug) {
                List<com.android.tools.smali.dexlib2.iface.MethodParameter> params = new ArrayList<>();
                for (com.android.tools.smali.dexlib2.iface.MethodParameter p : delegate.getParameters()) {
                    params.add(new com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter(p.getType(), null, null));
                }
                return params;
            }
            return delegate.getParameters();
        }
        @Override @javax.annotation.Nonnull public List<? extends CharSequence> getParameterTypes() { return delegate.getParameterTypes(); }
        @Override @javax.annotation.Nonnull public String getReturnType() { return delegate.getReturnType(); }
        @Override public int getAccessFlags() { return delegate.getAccessFlags(); }
        @Override @javax.annotation.Nonnull public Set<? extends com.android.tools.smali.dexlib2.iface.Annotation> getAnnotations() { return delegate.getAnnotations(); }
        @Override @javax.annotation.Nonnull public Set<com.android.tools.smali.dexlib2.HiddenApiRestriction> getHiddenApiRestrictions() { return delegate.getHiddenApiRestrictions(); }
        @Override @javax.annotation.Nullable public com.android.tools.smali.dexlib2.iface.MethodImplementation getImplementation() {
            com.android.tools.smali.dexlib2.iface.MethodImplementation impl = delegate.getImplementation();
            if (impl == null) return null;
            return new MethodImplementationStripper(impl, options);
        }
        @Override public int compareTo(@javax.annotation.Nonnull com.android.tools.smali.dexlib2.iface.reference.MethodReference o) { return delegate.compareTo(o); }
        @Override public void validateReference() throws com.android.tools.smali.dexlib2.iface.reference.Reference.InvalidReferenceException { delegate.validateReference(); }
    }

    private class MethodImplementationStripper implements com.android.tools.smali.dexlib2.iface.MethodImplementation {
        private final com.android.tools.smali.dexlib2.iface.MethodImplementation delegate;
        private final CompilationOptions options;

        public MethodImplementationStripper(com.android.tools.smali.dexlib2.iface.MethodImplementation delegate, CompilationOptions options) {
            this.delegate = delegate;
            this.options = options;
        }

        @Override public int getRegisterCount() { return delegate.getRegisterCount(); }
        @NonNull
        @Override public Iterable<? extends com.android.tools.smali.dexlib2.iface.instruction.Instruction> getInstructions() { return delegate.getInstructions(); }
        @NonNull
        @Override public List<? extends com.android.tools.smali.dexlib2.iface.TryBlock<? extends com.android.tools.smali.dexlib2.iface.ExceptionHandler>> getTryBlocks() { return delegate.getTryBlocks(); }

        @NonNull
        @Override public Iterable<? extends com.android.tools.smali.dexlib2.iface.debug.DebugItem> getDebugItems() {
            if (options.removeAllDebug) return new ArrayList<>();
            List<com.android.tools.smali.dexlib2.iface.debug.DebugItem> filtered = new ArrayList<>();
            for (com.android.tools.smali.dexlib2.iface.debug.DebugItem item : delegate.getDebugItems()) {
                boolean remove = false;
                switch (item.getDebugItemType()) {
                    case com.android.tools.smali.dexlib2.DebugItemType.SET_SOURCE_FILE:
                        if (options.removeDebugSource) remove = true;
                        break;
                    case com.android.tools.smali.dexlib2.DebugItemType.LINE_NUMBER:
                        if (options.removeDebugLine) remove = true;
                        break;
                    case com.android.tools.smali.dexlib2.DebugItemType.PROLOGUE_END:
                        if (options.removeDebugPrologue) remove = true;
                        break;
                    case com.android.tools.smali.dexlib2.DebugItemType.EPILOGUE_BEGIN:
                        if (options.removeDebugPrologue) remove = true;
                        break;
                    case com.android.tools.smali.dexlib2.DebugItemType.START_LOCAL:
                    case com.android.tools.smali.dexlib2.DebugItemType.END_LOCAL:
                    case com.android.tools.smali.dexlib2.DebugItemType.RESTART_LOCAL:
                    case com.android.tools.smali.dexlib2.DebugItemType.START_LOCAL_EXTENDED:
                        if (options.removeDebugLocal) remove = true;
                        break;
                }
                if (!remove) filtered.add(item);
            }
            return filtered;
        }
    }

}
