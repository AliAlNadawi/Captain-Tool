package io.captain.tools.core.dex;

import android.annotation.SuppressLint;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import io.github.rosemoe.sora.text.Content;

public class SmaliCursorUtils {

    private static final Pattern[] LABEL_PATTERNS = {
        Pattern.compile("^\\s*:([\\w.]+)"),
        Pattern.compile("(?:if-|goto|packed-switch|sparse-switch|fill-array-data|catch|catchall).*?:([\\w.]+)"),
        Pattern.compile("\\.try_(?:start|end)_([\\w.]+)"),
        Pattern.compile("0x[0-9a-f]+\\s*->\\s*:([\\w.]+)"),
        Pattern.compile("\\.param\\s+.*?\\s*:([\\w.]+)")
    };

    public static class MethodInfo {
        public int startLine = -1;
        public int endLine = -1;
        public String name;
        public String signature;

        public String getDisplayName() {
            if (name == null) return null;
            return String.format(Locale.US, "[%d-%d] : %s", startLine + 1, endLine + 1, name);
        }
    }

    public static String getCurrentMethodOrFieldName(CharSequence text, int cursorLine) {
        MethodInfo method = getMethodInfo(text, cursorLine);
        if (method != null && method.name != null) {
            return method.getDisplayName() + "()";
        }
        
        return getCurrentFieldName(text, cursorLine);
    }

    public static MethodInfo getMethodInfo(CharSequence text, int cursorLine) {
        MethodInfo info = new MethodInfo();
        int lineCount = getLineCount(text);
        if (cursorLine < 0 || cursorLine >= lineCount) return null;

        for (int i = cursorLine; i >= 0; i--) {
            String line = getLine(text, i);
            if (line == null) break;
            String trimmed = line.trim();
            if (trimmed.startsWith(".method ")) {
                info.startLine = i;
                info.signature = trimmed;
                
                String[] tokens = trimmed.split("\\s+");
                if (tokens.length > 0) {
                    String methodNamePart = tokens[tokens.length - 1];
                    int pIndex = methodNamePart.indexOf('(');
                    if (pIndex != -1) {
                        info.name = methodNamePart.substring(0, pIndex);
                    } else {
                        info.name = methodNamePart;
                    }
                }
                break;
            }
            if (i < cursorLine && trimmed.startsWith(".end method")) {
                return null;
            }
        }
        
        if (info.startLine == -1) return null;
        
        for (int j = info.startLine + 1; j < lineCount; j++) {
            String line = getLine(text, j);
            if (line == null) break;
            String trimmed = line.trim();
            if (trimmed.startsWith(".end method")) {
                info.endLine = j;
                if (cursorLine <= j) {
                    return info;
                }
                break;
            }
            if (trimmed.startsWith(".method ")) break;
        }
        
        return null;
    }
    
    @SuppressLint("DefaultLocale")
    private static String getCurrentFieldName(CharSequence text, int cursorLine) {
        String line = getLine(text, cursorLine);
        if (line == null) return null;
        String trimmed = line.trim();
        if (trimmed.startsWith(".field ")) {
            int colonIndex = trimmed.indexOf(':');
            if (colonIndex != -1) {
                String fieldPart = trimmed.substring(0, colonIndex);
                String[] parts = fieldPart.split("\\s+");
                if (parts.length > 0) {
                    return String.format(Locale.US, "[%d] : %s", cursorLine + 1, parts[parts.length - 1]);
                }
            }
        }
        return null;
    }

    private static int getLineCount(CharSequence text) {
        if (text instanceof Content) {
            return ((Content) text).getLineCount();
        }
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') count++;
        }
        return count;
    }

    private static String getLine(CharSequence text, int index) {
        if (text instanceof Content) {
            Content content = (Content) text;
            if (index < 0 || index >= content.getLineCount()) return null;
            return content.getLineString(index);
        } else {
            int start = 0;
            int count = 0;
            while (count < index) {
                int next = -1;
                for (int i = start; i < text.length(); i++) {
                    if (text.charAt(i) == '\n') {
                        next = i;
                        break;
                    }
                }
                if (next == -1) return null;
                start = next + 1;
                count++;
            }
            int end = -1;
            for (int i = start; i < text.length(); i++) {
                if (text.charAt(i) == '\n') {
                    end = i;
                    break;
                }
            }
            if (end == -1) end = text.length();
            return text.subSequence(start, end).toString();
        }
    }
    
    @SuppressLint("DefaultLocale")
    public static List<String> extractAllLabelLines(CharSequence text, int cursorLine) {
        return extractAllLabelLines(text, getMethodInfo(text, cursorLine));
    }

    @SuppressLint("DefaultLocale")
    public static List<String> extractAllLabelLines(CharSequence text, MethodInfo method) {
        List<String> labelLines = new ArrayList<>();
        if (method == null) return labelLines;
        
        for (int lineNum = method.startLine; lineNum <= method.endLine; lineNum++) {
            String line = getLine(text, lineNum);
            if (line == null) break;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed.startsWith(".field") || trimmed.startsWith(".method")) {
                continue;
            }
            
            for (Pattern p : LABEL_PATTERNS) {
                if (p.matcher(trimmed).find()) {
                    labelLines.add(String.format(Locale.US, "[%d] %s", lineNum + 1, trimmed));
                    break;
                }
            }
        }
        return labelLines;
    }
}
