package io.captain.tools.core.dex;

import android.os.Build;
import androidx.annotation.RequiresApi;
import java.util.*;
import java.util.regex.*;

public class SmaliMethodInvokeParser {
	
	private static final Set<String> PRIMITIVE_TYPES = new HashSet<>(Arrays.asList(
	"Z", "B", "S", "C", "I", "J", "F", "D", "V"
	));
	
	private final String className;
	
	public SmaliMethodInvokeParser(String className) {
		this.className = className;
	}
	
	@RequiresApi(api = Build.VERSION_CODES.O)
    public String generateInvokeCode(String methodSignature, String resultRegister) {
		MethodInfo methodInfo = parseMethodSignature(methodSignature);
		return buildInvokeInstruction(methodInfo, resultRegister);
	}
	
	private String buildInvokeInstruction(MethodInfo methodInfo, String resultRegister) {
		String invokeType = determineInvokeType(methodInfo);
		
		String registers = buildRegisterList(methodInfo, resultRegister);
		
		String paramTypes = buildParameterTypes(methodInfo);
		
		String instruction = invokeType + " {" + registers + "}, " + 
		className + "->" + methodInfo.methodName + 
		"(" + paramTypes + ")" + methodInfo.returnType;
		
		if (!methodInfo.returnType.equals("V")) {
			String moveResult = getMoveResultInstruction(methodInfo.returnType, resultRegister);
			instruction += "\n" + moveResult;
		}
		
		return instruction;
	}
	
	private String buildRegisterList(MethodInfo methodInfo, String resultRegister) {
		StringBuilder sb = new StringBuilder();
		
		if (!methodInfo.isStatic) {
			sb.append(resultRegister);
			if (!methodInfo.parameterTypes.isEmpty()) {
				sb.append(", ");
			}
		}
		
		for (int i = 0; i < methodInfo.parameterTypes.size(); i++) {
			if (i > 0) {
				sb.append(", ");
			}
			sb.append("v").append(i + 1);
		}
		
		return sb.toString();
	}
	
	private String buildParameterTypes(MethodInfo methodInfo) {
		StringBuilder sb = new StringBuilder();
		for (String param : methodInfo.parameterTypes) {
			sb.append(param);
		}
		return sb.toString();
	}
	
	private String getMoveResultInstruction(String returnType, String register) {
		if (isPrimitive(returnType)) {
			if (returnType.equals("J") || returnType.equals("D")) {
				return "move-result-wide " + register;
			}
			return "move-result " + register;
		}
		return "move-result-object " + register;
	}
	
	private boolean isPrimitive(String type) {
		return PRIMITIVE_TYPES.contains(type) || 
		(type.startsWith("[") && PRIMITIVE_TYPES.contains(type.substring(1)));
	}
	
	private String determineInvokeType(MethodInfo methodInfo) {
		if (methodInfo.methodName.equals("<init>")) {
			return "invoke-direct";
		} else if (methodInfo.isStatic) {
			return "invoke-static";
		} else if (methodInfo.isPrivate || methodInfo.isConstructor) {
			return "invoke-direct";
		} else {
			return "invoke-virtual";
		}
	}
	
	@RequiresApi(api = Build.VERSION_CODES.O)
    private MethodInfo parseMethodSignature(String signature) {
		MethodInfo info = new MethodInfo();
		
		Pattern pattern = Pattern.compile(
		"\\.method\\s+(?<modifiers>(?:[a-z]+\\s+)*)(?<name>[^\\s(]+)\\((?<params>[^)]*)\\)(?<return>\\S+)");
		Matcher matcher = pattern.matcher(signature);
		
		if (matcher.find()) {
			String modifiers = matcher.group("modifiers");
			if (modifiers != null) {
				String[] modifierParts = modifiers.trim().split("\\s+");
				for (String modifier : modifierParts) {
					switch (modifier) {
						case "static":
						info.isStatic = true;
						break;
						case "protected":
						info.isProtected = true;
						break;
						case "private":
						info.isPrivate = true;
						break;
						case "constructor":
						info.isConstructor = true;
						break;
						case "native":
						info.isNative = true;
						break;
					}
				}
			}
			
			info.methodName = matcher.group("name");
			
			String params = matcher.group("params");
            if (params != null && !params.isEmpty()) {
                info.parameterTypes = parseParameterTypes(params);
            }

			info.returnType = matcher.group("return");
		}
		
		return info;
	}
	
	private List<String> parseParameterTypes(String params) {
		List<String> types = new ArrayList<>();
		int pos = 0;
		while (pos < params.length()) {
			char c = params.charAt(pos);
			if (c == 'L') {
				int end = params.indexOf(';', pos);
				if (end == -1) end = params.length();
				types.add(params.substring(pos, end + 1));
				pos = end + 1;
			} else if (c == '[') {
				int baseStart = pos;
				while (pos < params.length() && params.charAt(pos) == '[') {
					pos++;
				}
				if (pos < params.length() && params.charAt(pos) == 'L') {
					int end = params.indexOf(';', pos);
					if (end == -1) end = params.length();
					types.add(params.substring(baseStart, end + 1));
					pos = end + 1;
				} else if (pos < params.length()) {
					types.add(params.substring(baseStart, pos + 1));
					pos++;
				}
			} else {
				types.add(String.valueOf(c));
				pos++;
			}
		}
		return types;
	}
	
	static class MethodInfo {
		boolean isStatic;
		boolean isProtected;
		boolean isPrivate;
		boolean isConstructor;
		boolean isNative;
		String methodName;
		List<String> parameterTypes = new ArrayList<>();
		String returnType;
	}
	
}
