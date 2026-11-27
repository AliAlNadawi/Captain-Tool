package io.captain.tools.core.dex;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import io.captain.tools.util.ZLog;

public class SmaliMethodBody {
    
    private String smaliFilePath;
    private String[] methodsToDraw;
    private boolean isExtractClassDetails = false;
    
    public SmaliMethodBody(String smaliFilePath, String[] methodsToDraw, boolean isExtractClassDetails) {
        this.smaliFilePath = smaliFilePath;
        this.methodsToDraw = methodsToDraw;
        this.isExtractClassDetails = isExtractClassDetails;
    }
    
    public String parseClassInSmali() {
        StringBuilder extractedCode = new StringBuilder();
        
        try (BufferedReader smaliFile = new BufferedReader(new FileReader(smaliFilePath))) {
            String line;
            StringBuilder methodBlock = new StringBuilder();
            boolean inMethod = false;
            
            while ((line = smaliFile.readLine()) != null) {
                String trimLine = line.trim();
                
                if(isExtractClassDetails && !inMethod){
                    if (trimLine.startsWith(".class") || trimLine.startsWith(".super")) {
                        extractedCode.append(line).append("\n");
                    }
                }
                
                if (trimLine.startsWith(".method")) {
                    inMethod = true;
                    methodBlock.setLength(0);
                    methodBlock.append(line).append("\n");
                } else if (inMethod) {
                    methodBlock.append(line).append("\n");
                }
                
                if (inMethod && trimLine.equals(".end method")) {
                    inMethod = false;
                    
                    String methodName = extractMethodName(methodBlock.toString());
                    if (containsMethod(methodsToDraw, methodName)) {
                        extractedCode.append(methodBlock);
                    }
                }
            }
        } catch (IOException e) {
            ZLog.e(e.toString());
        }
        
        return extractedCode.toString();
    }
    
    private String extractMethodName(String methodBlock) {
        String[] lines = methodBlock.split("\\n");
        if (lines.length > 0) {
            String firstLine = lines[0].trim();
            String[] splitLine = firstLine.split("\\s+");
            if (splitLine.length > 1 && ".method".equals(splitLine[0])) {
                return splitLine[splitLine.length - 1];
            }
        }
        return "";
    }
    
    private boolean containsMethod(String[] methodsToDraw, String methodName) {
        if (methodsToDraw == null || methodsToDraw.length == 0) {
            return false;
        }
        for (String method : methodsToDraw) {
            if (methodName.endsWith(method)) {
                return true;
            }
        }
        return false;
    }
}
