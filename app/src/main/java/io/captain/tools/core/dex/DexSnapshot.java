package io.captain.tools.core.dex;

import io.captain.tools.util.ZLog;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedClassDef;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedMethod;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedMethodImplementation;
import com.android.tools.smali.dexlib2.iface.MethodImplementation;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction;
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction;
import com.android.tools.smali.dexlib2.iface.reference.FieldReference;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.iface.reference.StringReference;
import com.android.tools.smali.dexlib2.iface.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Professional DEX Snapshot Indexer.
 * Precision-mapped for Surgical, Relocation, and Native injection paths.
 */
public class DexSnapshot {
    
    private final DexBackedDexFile dexFile;
    private final Map<String, MethodLocation> methodMap = new HashMap<>();
    private final Map<String, Integer> classDataMap = new HashMap<>();
    private final Map<String, Integer> classDefItemOffsetMap = new HashMap<>();
    private final Map<String, Integer> methodCountMap = new HashMap<>();
    private final Map<String, Integer> fieldCountMap = new HashMap<>();
    
    private final Set<String> stringPool = new HashSet<>();
    private final Set<String> typePool = new HashSet<>();
    private final Map<String, Integer> stringToIndexMap = new HashMap<>();
    private final Map<String, Integer> typeToIndexMap = new HashMap<>();

    private boolean poolsIndexed = false;
    private boolean classesIndexed = false;

    public DexSnapshot(DexBackedDexFile dexFile) {
        this.dexFile = dexFile;
    }

    private synchronized void ensurePoolsIndexed() {
        if (poolsIndexed) return;
        try {
            List<String> strings = dexFile.getStringSection();
            for (int i = 0; i < strings.size(); i++) {
                String s = strings.get(i);
                stringPool.add(s);
                stringToIndexMap.put(s, i);
            }
            
            List<String> types = dexFile.getTypeSection();
            for (int i = 0; i < types.size(); i++) {
                String t = types.get(i);
                typePool.add(t);
                typeToIndexMap.put(t, i);
            }
        } catch (Exception e) {
            ZLog.w("Pool indexing fallback: " + e.getMessage());
        }
        poolsIndexed = true;
    }

    private synchronized void ensureClassesIndexed() {
        if (classesIndexed) return;
        long startTime = System.currentTimeMillis();
        int methodCountTotal = 0;
        try {
            for (DexBackedClassDef classDef : dexFile.getClasses()) {
                String classType = classDef.getType();
                
                int classDefItemOff = getInternalClassDefOffset(classDef);
                classDefItemOffsetMap.put(classType, classDefItemOff);

                int classDataOffset = dexFile.getBuffer().readSmallUint(classDefItemOff + 24);
                if (classDataOffset > 0) {
                    classDataMap.put(classType, classDataOffset);
                }

                int directIdx = 0;
                int virtualIdx = 0;
                int currentClassMethodCount = 0;

                for (DexBackedMethod method : classDef.getMethods()) {
                    currentClassMethodCount++;
                    MethodImplementation impl = method.getImplementation();
                    
                    String methodId = classType + "->" + method.getName() + "(" + String.join("", method.getParameters()) + ")" + method.getReturnType();

                    boolean isDirect = (method.getAccessFlags() & 0x10008) != 0 || // STATIC or CONSTRUCTOR
                                      (method.getAccessFlags() & 0x0002) != 0;   // PRIVATE
                    
                    int relativeIdx = isDirect ? directIdx++ : virtualIdx++;

                    if (impl instanceof DexBackedMethodImplementation) {
                        DexBackedMethodImplementation dexImpl = (DexBackedMethodImplementation) impl;
                        int codeOffset = getInternalCodeOffset(dexImpl);
                        int insnsSize = dexFile.getBuffer().readInt(codeOffset + 12) * 2;
                        int insnsOffset = codeOffset + 16;
                        
                        methodMap.put(methodId, new MethodLocation(
                                codeOffset, 
                                dexImpl.getSize(), 
                                insnsOffset,
                                insnsSize,
                                relativeIdx, 
                                isDirect,
                                dexImpl.getRegisterCount()
                        ));
                        methodCountTotal++;
                    } else {
                        // ABSTRACT/NATIVE
                        methodMap.put(methodId, new MethodLocation(-1, 0, -1, 0, relativeIdx, isDirect, 0));
                    }
                }
                
                int fieldCount = 0;
                for (com.android.tools.smali.dexlib2.iface.Field ignored : classDef.getFields()) fieldCount++;
                
                methodCountMap.put(classType, currentClassMethodCount);
                fieldCountMap.put(classType, fieldCount);
            }
            ZLog.d("Indexed " + methodCountTotal + " methods in " + (System.currentTimeMillis() - startTime) + "ms");
        } catch (Exception e) {
            ZLog.e("DEX index error: " + e.getMessage());
        }
        classesIndexed = true;
    }

    public boolean stringExists(String value) { 
        ensurePoolsIndexed();
        return stringPool.contains(value); 
    }
    
    public boolean typeExists(String value) { 
        ensurePoolsIndexed();
        return typePool.contains(value); 
    }
    
    public int getStringCount() { 
        ensurePoolsIndexed();
        return stringPool.size(); 
    }
    
    public int getTypeCount() { 
        ensurePoolsIndexed();
        return typePool.size(); 
    }
    
    public int getStringIndex(String value) { 
        ensurePoolsIndexed();
        return stringToIndexMap.getOrDefault(value, -1); 
    }
    
    public int getTypeIndex(String value) { 
        ensurePoolsIndexed();
        return typeToIndexMap.getOrDefault(value, -1); 
    }
    
    private int getInternalClassDefOffset(DexBackedClassDef classDef) throws Exception {
        java.lang.reflect.Field field = DexBackedClassDef.class.getDeclaredField("classDefOffset");
        field.setAccessible(true);
        return field.getInt(classDef);
    }

    private int getInternalCodeOffset(DexBackedMethodImplementation impl) throws Exception {
        java.lang.reflect.Field field = DexBackedMethodImplementation.class.getDeclaredField("codeOffset");
        field.setAccessible(true);
        return field.getInt(impl);
    }

    public Integer getClassDataOffset(String classType) { 
        ensureClassesIndexed();
        return classDataMap.get(classType); 
    }
    
    public Integer getClassDefItemOffset(String classType) { 
        ensureClassesIndexed();
        return classDefItemOffsetMap.get(classType); 
    }
    
    public boolean hasClass(String classType) { 
        ensureClassesIndexed();
        return classDataMap.containsKey(classType); 
    }
    
    public int getMethodCount(String classType) { 
        ensureClassesIndexed();
        return methodCountMap.getOrDefault(classType, 0); 
    }
    
    public int getFieldCount(String classType) { 
        ensureClassesIndexed();
        return fieldCountMap.getOrDefault(classType, 0); 
    }

    public MethodLocation getMethodLocation(String classType, String methodName, List<? extends CharSequence> methodParams, String returnType) {
        ensureClassesIndexed();
        String methodId = classType + "->" + methodName + "(" + String.join("", methodParams) + ")" + returnType;
        return methodMap.get(methodId);
    }

    public byte[] getRawBuffer() { return dexFile.getBuffer().getBuf(); }
    public DexBackedDexFile getDexFile() { return dexFile; }
    public String getDexPath() { return null; } // Will be handled by Repository

    public static class MethodLocation {
        public final int codeOffset;
        public final int size;
        public final int insnsOffset;
        public final int insnsSize;
        public final int methodIndex; // Relative index inside class (direct or virtual)
        public final boolean isDirect;
        public final int registers;

        public MethodLocation(int codeOffset, int size, int insnsOffset, int insnsSize, int methodIndex, boolean isDirect, int registers) {
            this.codeOffset = codeOffset;
            this.size = size;
            this.insnsOffset = insnsOffset;
            this.insnsSize = insnsSize;
            this.methodIndex = methodIndex;
            this.isDirect = isDirect;
            this.registers = registers;
        }
    }
}
