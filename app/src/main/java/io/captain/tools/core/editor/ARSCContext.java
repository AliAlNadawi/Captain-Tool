package io.captain.tools.core.editor;

import java.util.HashMap;
import java.util.Map;

/**
 * Provides context from resources.arsc to the XML decoder.
 * This is Phase 2's core linking mechanism.
 */
public class ARSCContext {
    private final Map<Integer, String> idToName = new HashMap<>();

    private static String lastApkPath = null;
    private static ARSCContext lastContext = null;

    public static synchronized ARSCContext getCached(String apkPath) {
        if (apkPath != null && apkPath.equals(lastApkPath)) return lastContext;
        return null;
    }

    public static synchronized void setCache(String apkPath, ARSCContext context) {
        lastApkPath = apkPath;
        lastContext = context;
    }

    public void addResource(int resId, String type, String name) {
        idToName.put(resId, "@" + type + "/" + name);
    }

    public String resolve(int resId) {
        return idToName.get(resId);
    }

    public Integer resolveToId(String reference) {
        // reference: @string/app_name -> find 0x7f...
        for (Map.Entry<Integer, String> entry : idToName.entrySet()) {
            if (entry.getValue().equals(reference)) return entry.getKey();
        }
        return null;
    }
    
    public void clear() {
        idToName.clear();
    }
}
