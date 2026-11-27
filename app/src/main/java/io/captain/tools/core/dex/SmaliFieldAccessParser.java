package io.captain.tools.core.dex;

import android.os.Build;
import androidx.annotation.RequiresApi;
import java.util.*;
import java.util.regex.*;

public class SmaliFieldAccessParser {
	
	private static final Map<String, String> TYPE_SUFFIXES = new HashMap<String, String>() {{
			put("Z", "boolean");
			put("B", "byte");
			put("S", "short");
			put("C", "char");
			put("J", "wide");
			put("F", "float");
			put("D", "wide");
		}};
	
	private final String className;
	
	public SmaliFieldAccessParser(String className) {
		this.className = className;
	}
	
	@RequiresApi(api = Build.VERSION_CODES.O)
    public String generateGetCode(String fieldSignature) {
		FieldInfo fieldInfo = parseFieldSignature(fieldSignature);
		return generateGetCode(fieldInfo);
	}
	
	@RequiresApi(api = Build.VERSION_CODES.O)
    public String generatePutCode(String fieldSignature) {
		FieldInfo fieldInfo = parseFieldSignature(fieldSignature);
		return generatePutCode(fieldInfo);
	}
	
	private String generateGetCode(FieldInfo fieldInfo) {
		String prefix = fieldInfo.isStatic ? "s" : "i";
		String suffix = getTypeSuffix(fieldInfo.fieldType);
		
		return String.format("%sget%s v0%s, %s->%s:%s",
		prefix,
		suffix,
		fieldInfo.isStatic ? "" : ", v1",
		className,
		fieldInfo.fieldName,
		fieldInfo.fieldType
		);
	}
	
	private String generatePutCode(FieldInfo fieldInfo) {
		String prefix = fieldInfo.isStatic ? "s" : "i";
		String suffix = getTypeSuffix(fieldInfo.fieldType);
		
		return String.format("%sput%s v0%s, %s->%s:%s",
		prefix,
		suffix,
		fieldInfo.isStatic ? "" : ", v1",
		className,
		fieldInfo.fieldName,
		fieldInfo.fieldType
		);
	}
	
	private static String getTypeSuffix(String fieldType) {
		if (TYPE_SUFFIXES.containsKey(fieldType)) {
			return "-" + TYPE_SUFFIXES.get(fieldType);
		}
		return fieldType.startsWith("[") || fieldType.startsWith("L") ? "-object" : "";
	}
	
	@RequiresApi(api = Build.VERSION_CODES.O)
    private FieldInfo parseFieldSignature(String signature) {
		FieldInfo info = new FieldInfo();
		Matcher matcher = Pattern.compile(
		"\\.field\\s+(?:[^\\s:]+\\s+)*(?<name>[^\\s:]+):(?<type>\\S+)")
		.matcher(signature);
		
		if (matcher.find()) {
			info.isStatic = signature.contains(" static ");
			info.fieldName = matcher.group("name");
			info.fieldType = matcher.group("type");
		}
		return info;
	}
	
	static class FieldInfo {
		boolean isStatic;
		String fieldName;
		String fieldType;
	}
}
