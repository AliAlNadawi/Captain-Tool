/*
 * Captain Tools - Professional DEX Visualizer
 * Copyright 2026, Captain Tools Team
 */


package io.captain.tools.core.dex.GraphDot;
import java.util.HashMap;
import java.util.Map;
import io.captain.tools.util.ZLog;

/*
Captain Tools Core Engine
*/
public class ClassInSmali {
    public String className;
    public Map<String, Method> methodDict = new HashMap<>();

    public ClassInSmali(String className) {
        this.className = className;
    }

    public ClassInSmali() {
    }

	public Map<String, Method> getMethodDict() {
        return methodDict;
    }

    public void setClassName(String className) throws Exception {
        if (this.className != null) {
            throw new Exception("More than one class in smali file!");
        }
        this.className = className;
    }

    public void addMethod(String methodName) throws Exception {
        if (methodDict.containsKey(methodName)) {
            throw new Exception("There are methods with the same name\nmethod name = " + methodName);
        }
        methodDict.put(methodName, new Method(methodName));
    }

    public void addMethodIns(String methodName, String ins, int lineNum) {
        if (!methodDict.containsKey(methodName)) {
            ZLog.e("method->" + methodName + " does not exist");
        }
        Method method = methodDict.get(methodName);
        if (method != null) {
            method.addIns(ins, lineNum);
        }
    }
}