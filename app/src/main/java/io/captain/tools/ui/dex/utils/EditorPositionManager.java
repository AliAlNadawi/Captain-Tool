package io.captain.tools.ui.dex.utils;

import android.content.Context;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.Map;

public class EditorPositionManager {
    private static final String FILE_NAME = "editor_positions.json";
    private static EditorPositionManager instance;
    private final File file;
    private Map<String, Position> positions = new HashMap<>();
    private final Gson gson = new Gson();

    public static class Position {
        public int lineno;
        public int column;

        public Position(int lineno, int column) {
            this.lineno = lineno;
            this.column = column;
        }
    }

    private EditorPositionManager(Context context) {
        file = new File(context.getFilesDir(), FILE_NAME);
        load();
    }

    public static synchronized EditorPositionManager getInstance(Context context) {
        if (instance == null) {
            instance = new EditorPositionManager(context.getApplicationContext());
        }
        return instance;
    }

    private void load() {
        if (file.exists()) {
            String json = FileUtil.readFile(file.getAbsolutePath());
            if (json != null && !json.isEmpty()) {
                try {
                    Type type = new TypeToken<Map<String, Position>>() {}.getType();
                    Map<String, Position> loaded = gson.fromJson(json, type);
                    if (loaded != null) {
                        positions = loaded;
                    }
                } catch (Exception e) {
                    positions = new HashMap<>();
                }
            }
        }
    }

    public void savePosition(String className, int lineno, int column) {
        positions.put(className, new Position(lineno, column));
        persist();
    }

    private void persist() {
        String json = gson.toJson(positions);
        FileUtil.writeFile(file.getAbsolutePath(), json);
    }

    public Position getPosition(String className) {
        return positions.get(className);
    }

    public void removePosition(String className) {
        if (positions.containsKey(className)) {
            positions.remove(className);
            persist();
        }
    }

    public void clear() {
        if (file.exists()) {
            file.delete();
        }
        positions.clear();
    }
}
