package io.captain.tools.core.dex;

import android.content.Context;
import org.json.JSONArray;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Set;
import io.captain.tools.util.ZLog;

public class SmaliInstructionHelper {
	private static final Set<String> INSTRUCTIONS = new HashSet<>();
	
	public static void init(Context context) {
		if (!INSTRUCTIONS.isEmpty()) return;
		try {
			InputStream is = context.getAssets().open("smali_instructions.json");
			BufferedReader reader = new BufferedReader(new InputStreamReader(is));
			StringBuilder sb = new StringBuilder();
			String line;
			while ((line = reader.readLine()) != null) {
				sb.append(line);
			}
			JSONArray jsonArray = new JSONArray(sb.toString());
			for (int i = 0; i < jsonArray.length(); i++) {
				INSTRUCTIONS.add(jsonArray.getString(i));
			}
		} catch (Exception e) {
			ZLog.e(e.toString());
		}
	}
	
	public static boolean isSmaliInstruction(String word) {
		if (word == null) return false;
		
		if (INSTRUCTIONS.contains(word)) return true;
		
		for (String instruction : INSTRUCTIONS) {
			if (word.startsWith(instruction) && 
			(word.length() == instruction.length() || 
			word.charAt(instruction.length()) == '-' ||
			word.charAt(instruction.length()) == '/')) {
				return true;
			}
		}
		return false;
	}
	
	public static String[] getAllSmaliInstructions() {
		return INSTRUCTIONS.toArray(new String[0]);
	}
}
