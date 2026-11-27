package io.captain.tools.ui.dex;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.eclipse.tm4e.core.registry.IGrammarSource;
import org.eclipse.tm4e.core.registry.IThemeSource;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.InputStreamReader;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Objects;

import io.github.rosemoe.sora.event.ContentChangeEvent;
import io.github.rosemoe.sora.event.SelectionChangeEvent;
import io.github.rosemoe.sora.lang.EmptyLanguage;
import io.github.rosemoe.sora.lang.Language;
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme;
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage;
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry;
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver;
import io.github.rosemoe.sora.text.Content;
import io.github.rosemoe.sora.text.Cursor;
import io.github.rosemoe.sora.widget.CodeEditor;
import io.github.rosemoe.sora.widget.SymbolInputView;
import io.github.rosemoe.sora.widget.component.EditorTextActionWindow;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;
import io.captain.tools.R;
import io.captain.tools.ui.editor.engine.SmaliLanguage;
import io.captain.tools.ui.editor.engine.TextMateHub;
import io.captain.tools.ui.dex.DexEliteEditorActivity;
import io.captain.tools.core.dex.SmaliInstructionHelper;
import io.captain.tools.ui.dex.utils.CustomAutoComplete;
import io.captain.tools.ui.dex.utils.SmaliLabelDialog;
import io.captain.tools.ui.dex.utils.CaptainNotify;
import io.captain.tools.ui.dex.utils.DexEditorUtil;
import io.captain.tools.core.dex.SmaliCursorUtils;
import io.captain.tools.ui.dex.utils.EditorPositionManager;
import io.captain.tools.core.dex.SmaliHelper;
import io.captain.tools.ui.dex.utils.UIHelper;
import io.captain.tools.ui.dex.TextActionWindow;


public class SmaliEliteFragment extends Fragment implements EliteNavigationDialog.OnElementSelectedListener {

    private String className;
    private String title;
    private String initialContentText;

    private io.captain.tools.ui.editor.engine.CaptainEditorView smaliEditor;
    private ProgressBar loadingProgress;
    private io.captain.tools.ui.editor.component.SearchOverlay searchOverlay;
    private TextView textviewLineNo;
    private TextView methodName;
    private LinearLayout symbolBar;

    private EditorPositionManager positionManager;
    private SharedPreferences editor_prefs;
    private SharedPreferences sharedPreferences;
    private SharedPreferences.Editor preferencesEditor;
    private PackageManager packageManager;
    private String savedFont = "normal";
    private boolean isClosing = false;
    private boolean isReload = false;
    private boolean isInitializing = true;
    private String tempSmaliPath;

    private SmaliCursorUtils.MethodInfo currentMethodInfo;

    private static boolean tmRegistered = false;

    public interface FileSaveCallback {
        void onFileSaved(String filePath);
    }

    public static SmaliEliteFragment newInstance(String className, String title, String content) {
        SmaliEliteFragment fragment = new SmaliEliteFragment();
        Bundle args = new Bundle();
        args.putString("className", className);
        args.putString("title", title);
        args.putString("content", content);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            className = getArguments().getString("className");
            title = getArguments().getString("title");
            initialContentText = getArguments().getString("content");
        }
        tempSmaliPath = requireContext().getFilesDir() + "/tmp_" + className.hashCode() + ".smali";
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_elite_smali_editor, container, false);
        initViews(view);
        initializeLogic();
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
    }

    @Override
    public void onResume() {
        super.onResume();
        Activity activity = getActivity();
        if (activity instanceof DexEliteEditorActivity) {
            DexEliteEditorActivity.EditorTab tab = ((DexEliteEditorActivity) activity).getTabForClassName(className);
            if (tab != null && smaliEditor != null) {
                smaliEditor.setEditable(!tab.isReadOnly);
            }
        }
    }

    private void initViews(View view) {
        smaliEditor = view.findViewById(R.id.smali_editor);
        loadingProgress = view.findViewById(R.id.loading_progress);
        View searchOverlayView = view.findViewById(R.id.searchOverlay);
        if (searchOverlayView != null) {
            searchOverlay = new io.captain.tools.ui.editor.component.SearchOverlay(searchOverlayView, smaliEditor);
        }
        View fabSearch = view.findViewById(R.id.fabSearch);
        if (fabSearch != null) {
            fabSearch.setOnClickListener(v -> showSearchPanel());
        }
        TextView textviewLeft = view.findViewById(R.id.textview_left);
        textviewLineNo = view.findViewById(R.id.textview_lineNo);
        methodName = view.findViewById(R.id.methodName);
        symbolBar = view.findViewById(R.id.symbolBar);
        LinearLayout linearLeft = view.findViewById(R.id.linear_left);
        LinearLayout linearRight = view.findViewById(R.id.linear_right);

        View.OnLongClickListener selectMethodListener = new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (currentMethodInfo != null && currentMethodInfo.startLine != -1 && currentMethodInfo.endLine != -1) {
                    smaliEditor.setSelectionRegion(currentMethodInfo.startLine, 0, currentMethodInfo.endLine, smaliEditor.getText().getColumnCount(currentMethodInfo.endLine));
                    return true;
                }
                return false;
            }
        };
        textviewLineNo.setOnLongClickListener(selectMethodListener);
        linearRight.setOnLongClickListener(selectMethodListener);

        positionManager = EditorPositionManager.getInstance(requireContext());
        editor_prefs = requireContext().getSharedPreferences("editor_prefs", Context.MODE_PRIVATE);
        sharedPreferences = requireContext().getSharedPreferences("SelectedTranslationPackageName", 0);
        preferencesEditor = sharedPreferences.edit();
        packageManager = requireContext().getPackageManager();

        textviewLeft.setText(title);

        linearLeft.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (getActivity() instanceof DexEliteEditorActivity) {
                    ((DexEliteEditorActivity) getActivity()).toggleDrawer();
                }
            }
        });

        linearLeft.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                PopupMenu popupMenu = new PopupMenu(requireContext(), v);
                Menu menu = popupMenu.getMenu();
                menu.add(1, 1, 1, title);
                menu.add(2, 2, 2, className.replace('/', '.'));
                menu.add(3, 3, 3, className);
                menu.add(4, 4, 4, "L" + className + ";");
                menu.add(5,5, 5, "Locate");

                popupMenu.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem menuItem) {
                        int id = menuItem.getItemId();
                        if (id == 5) {
                            Activity activity = getActivity();
                            if (activity instanceof DexEliteEditorActivity) {
                                ((DexEliteEditorActivity) activity).locateClass(className);
                            }
                        } else {
                            UIHelper.copyToClipboard(requireContext(), Objects.requireNonNull(menuItem.getTitle()).toString());
                        }
                        return true;
                    }
                });

                popupMenu.show();
                return true;
            }
        });

        linearRight.setVisibility(View.GONE);
        linearRight.setOnClickListener(null);
    }

    @SuppressLint("DefaultLocale")
    private void initializeLogic() {
        smaliEditor.setLineNumberEnabled(true);
        // Captain Fix: Use a more robust initialization that ensures content is set
        // even if the fragment is newly added.
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                // We check context instead of isAdded to be safer during early lifecycle
                if (getContext() == null) {
                    // Try again in a bit if not attached yet
                    new Handler(Looper.getMainLooper()).postDelayed(this, 50);
                    return;
                }
                
                updateEditorUI();
                loadEditorSettings(true);
                setupSymbolBar();

                if (initialContentText != null) {
                    if (initialContentText.trim().isEmpty()) {
                        smaliEditor.setText("// Error: Content is empty or failed to decompile.");
                    } else {
                        smaliEditor.setText(initialContentText);
                    }
                    postInitialize(false);
                } else {
                    loadSmaliInBackground();
                }
            }
        });

        smaliEditor.subscribeEvent(ContentChangeEvent.class, new io.github.rosemoe.sora.event.EventReceiver<ContentChangeEvent>() {
            @Override
            public void onReceive(@NonNull ContentChangeEvent event, @NonNull io.github.rosemoe.sora.event.Unsubscribe unsubscribe) {
                if (isInitializing) return;
                Activity act = getActivity();
                if (act instanceof DexEliteEditorActivity) {
                    ((DexEliteEditorActivity) act).onContentModified(className);
                    ((DexEliteEditorActivity) act).handleUndoRedo();
                }
                if (!isReload && !isClosing) {
                    int position = smaliEditor.getCursor().getLeftLine();
                    positionManager.savePosition(className, position, smaliEditor.getCursor().getLeftColumn());
                }
                isReload = false;
            }
        });

        smaliEditor.subscribeEvent(SelectionChangeEvent.class, new io.github.rosemoe.sora.event.EventReceiver<SelectionChangeEvent>() {
            @Override
            public void onReceive(@NonNull SelectionChangeEvent event, @NonNull io.github.rosemoe.sora.event.Unsubscribe unsubscribe) {
                Cursor cursor = smaliEditor.getCursor();
                Content text = smaliEditor.getText();
                int line = cursor.getLeftLine() + 1;
                int column = cursor.getLeftColumn() + 1;

                if (!isReload && !isInitializing && !isClosing) {
                    positionManager.savePosition(className, cursor.getLeftLine(), cursor.getLeftColumn());
                }

                currentMethodInfo = SmaliCursorUtils.getMethodInfo(text, cursor.getLeftLine());

                StringBuilder positionText = new StringBuilder();
                positionText.append(String.format("%d:%d", line, column));

                if (currentMethodInfo != null && currentMethodInfo.startLine != -1 && currentMethodInfo.endLine != -1) {
                    positionText.append(" [").append(currentMethodInfo.startLine + 1).append("-").append(currentMethodInfo.endLine + 1).append("]");
                }

                if (cursor.isSelected()) {
                    String selectedText = text.subSequence(cursor.getLeft(), cursor.getRight()).toString();
                    positionText.append(" (").append(selectedText.length()).append(")");
                }
                textviewLineNo.setText(positionText.toString());

                String currentElement;
                if (currentMethodInfo != null && currentMethodInfo.name != null) {
                    currentElement = currentMethodInfo.getDisplayName() + "()";
                } else {
                    currentElement = SmaliCursorUtils.getCurrentMethodOrFieldName(text, cursor.getLeftLine());
                }
                methodName.setText(currentElement != null ? currentElement : "...");
            }
        });
    }

    private void loadSmaliInBackground() {
        if (loadingProgress != null) loadingProgress.setVisibility(View.VISIBLE);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Activity activity = getActivity();
                    if (activity instanceof DexEliteEditorActivity) {
                        final DexEliteEditorActivity dexActivity = (DexEliteEditorActivity) activity;
                        final String smaliCode = DexEliteEditorActivity.classTree.getSmaliByType(Objects.requireNonNull(DexEliteEditorActivity.classTree.classMap.get(className)));
                        runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
                                initialContentText = smaliCode;
                                smaliEditor.setText(smaliCode);
                                final DexEliteEditorActivity.EditorTab tab = dexActivity.getTabForClassName(className);
                                if (tab != null) tab.content = smaliCode;
                                boolean hasPending = tab != null && (tab.pendingLine != -1 || (tab.pendingQuery != null && !tab.pendingQuery.isEmpty()));
                                postInitialize(hasPending);
                                if (hasPending) {
                                    new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                                        @Override
                                        public void run() {
                                            if (smaliEditor == null) return;
                                            smaliEditor.requestFocus();
                                            if (tab.pendingLine != -1) {
                                                navigateTo(tab.pendingLine, tab.pendingColumn, tab.pendingQuery);
                                                tab.pendingLine = -1;
                                                tab.pendingColumn = -1;
                                                tab.pendingQuery = null;
                                            } else if (tab.pendingQuery != null) {
                                                extractMethodFieldInfo(tab.pendingQuery);
                                                tab.pendingQuery = null;
                                            }
                                        }
                                    }, 200);
                                }
                            }
                        });
                    }
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (loadingProgress != null) loadingProgress.setVisibility(View.GONE);
                            CaptainNotify.show(getContext(), getString(R.string.error), e.toString(), getString(R.string.close));
                        }
                    });
                }
            }
        }).start();
    }

    private void postInitialize(boolean skipRestorePosition) {
        Activity activity = getActivity();
        if (activity instanceof DexEliteEditorActivity) {
            DexEliteEditorActivity.EditorTab tab = ((DexEliteEditorActivity) activity).getTabForClassName(className);
            if (tab != null) {
                smaliEditor.setEditable(!tab.isReadOnly);
            }
        }
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() { isInitializing = false; }
        });
        if (!skipRestorePosition) {
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        EditorPositionManager.Position pos = positionManager.getPosition(className);
                        if (pos != null) {
                            int line = pos.lineno;
                            int column = pos.column;
                            if (line >= 0 && line < smaliEditor.getText().getLineCount()) {
                                smaliEditor.jumpToLine(line);
                                smaliEditor.getCursor().set(line, column);
                            }
                        }
                    } catch (Exception ignored) {}
                }
            }, 100);
        }
    }

    private static Language cachedSmaliLanguage;
    private static Language cachedJavaLanguage;
    private static EditorColorScheme cachedColorScheme;
    private static String[] cachedInstructions;

    public static void clearCache() {
        cachedSmaliLanguage = null;
        cachedJavaLanguage = null;
        cachedColorScheme = null;
        cachedInstructions = null;
    }

    public static synchronized void ensureLanguageInitialized(Context context) {
        if (cachedSmaliLanguage != null && cachedJavaLanguage != null && cachedColorScheme != null) return;
        try {
            cachedSmaliLanguage = new SmaliLanguage();
            cachedJavaLanguage = TextMateHub.INSTANCE.createLanguage(context, "java");
            cachedColorScheme = TextMateHub.INSTANCE.getColorScheme(context);
            cachedInstructions = SmaliInstructionHelper.getAllSmaliInstructions();
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("Static init error", e);
        }
    }

    private static void initTMStatic(Context context) {
        if (tmRegistered) return;
        try {
            FileProviderRegistry.getInstance().addFileProvider(new AssetsFileResolver(context.getAssets()));
            tmRegistered = true;
        } catch (Exception ignored) {}
    }

    private void updateEditorUI() {
        View view = getView();
        Context ctx = requireContext();
        
        io.captain.tools.ui.editor.engine.SmaliLanguage.init(ctx);
        smaliEditor.setEditorLanguage(new io.captain.tools.ui.editor.engine.SmaliLanguage());
        
        io.github.rosemoe.sora.widget.schemes.EditorColorScheme scheme = io.captain.tools.ui.editor.engine.SmaliLanguage.getColorScheme();
        if (scheme != null) {
            smaliEditor.setColorScheme(scheme);
        } else {
            smaliEditor.setupCaptainTheme();
        }
        
        if (symbolBar != null && symbolBar.getParent() instanceof View) {
            ((View) symbolBar.getParent().getParent()).setVisibility(View.VISIBLE);
        }
        smaliEditor.setEditable(true);
        if (view != null) view.findViewById(R.id.linear_header).setVisibility(View.VISIBLE);
    }

    private void setupSymbolBar() {
        if (symbolBar == null) return;
        symbolBar.removeAllViews();
        String[] symbols = {
                "v0", "v1", "v2", "v3", "v4", "v5",
                "p0", "p1", "p2", "p3", "p4", "p5"
        };

        for (final String symbol : symbols) {
            android.widget.Button btn = new android.widget.Button(requireContext(), null, android.R.attr.borderlessButtonStyle);
            btn.setText(symbol);
            btn.setTextColor(0xFF80D8FF);
            btn.setAllCaps(false);
            btn.setPadding(25, 0, 25, 0);
            btn.setTextSize(13);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    smaliEditor.insertText(symbol, symbol.length());
                }
            });
            symbolBar.addView(btn);
        }
    }

    public void loadEditorSettings(boolean loadTypeface) {
        smaliEditor.setTextSize(14f);
        smaliEditor.setLineNumberEnabled(true);
        smaliEditor.setLineSpacing(2.0f, 1.1f);
        smaliEditor.setLineNumberMarginLeft(2f);
        smaliEditor.setWordwrap(editor_prefs.getBoolean("wrap_text", false));
        if (loadTypeface) {
            Typeface typeface = savedFont.equals("normal") ? Typeface.DEFAULT : Typeface.MONOSPACE;
            smaliEditor.setTypefaceText(typeface);
            smaliEditor.setTypefaceLineNumber(typeface);
        }
        smaliEditor.replaceComponent(EditorTextActionWindow.class, new TextActionWindow(smaliEditor, new TextActionCallback(className)));
    }

    private void reloadText() {
        String smaliCode = smaliEditor.getText().toString();
        smaliEditor.setText(smaliCode);
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    EditorPositionManager.Position pos = positionManager.getPosition(className);
                    if (pos != null) smaliEditor.jumpToLine(pos.lineno);
                } catch (Exception ignored) {}
            }
        }, 200);
    }

    private void runOnUiThread(Runnable runnable) {
        if (getActivity() != null) getActivity().runOnUiThread(runnable);
    }

    public void setClosing(boolean closing) { this.isClosing = closing; }
    public CodeEditor getEditor() { return smaliEditor; }
    public String getCode() { return smaliEditor.getText().toString(); }
    public String getClassName() { return className; }

    public void showSearchPanel() {
        if (searchOverlay != null) {
            searchOverlay.show(true);
        } else if (smaliEditor != null) {
            try {
                java.lang.reflect.Method method = smaliEditor.getSearcher().getClass().getMethod("showSearchPanel");
                method.invoke(smaliEditor.getSearcher());
            } catch (Exception ignored) {
            }
        }
    }

    public void navigateTo(int lineNum, String query) { navigateTo(lineNum, -1, query); }
    public void navigateTo(final int lineNum, final int column, final String query) {
        if (smaliEditor == null) return;
        if (smaliEditor.getText().getLineCount() <= lineNum) {
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override public void run() { navigateTo(lineNum, column, query); }
            }, 100);
            return;
        }
        try {
            smaliEditor.jumpToLine(lineNum);
            if (column >= 0) smaliEditor.getCursor().set(lineNum, column);
            String lineText = smaliEditor.getText().getLineString(lineNum);
            if (query != null && !query.isEmpty()) {
                int start = lineText.toLowerCase().indexOf(query.toLowerCase());
                if (start != -1) smaliEditor.setSelectionRegion(lineNum, start, lineNum, start + query.length());
            }
        } catch (Exception ignored) {}
    }

    public void showMethodFieldList() {
        if (smaliEditor == null) return;
        EliteNavigationDialog dialog = EliteNavigationDialog.newInstance(smaliEditor.getText().toString());
        dialog.setOnElementSelectedListener(this);
        dialog.show(getChildFragmentManager(), "EliteNav");
    }

    @Override
    public void onElementSelected(int line, String name) {
        navigateTo(line, name);
    }

    @Override
    public void onActionRequested(int actionType, String name, int startLine, int endLine) {
        Activity activity = getActivity();
        if (!(activity instanceof DexEliteEditorActivity)) return;
        DexEliteEditorActivity dexActivity = (DexEliteEditorActivity) activity;

        if (actionType == EliteNavigationDialog.ACTION_JAVA) {
            dexActivity.smali2java(this, name);
        } else if (actionType == EliteNavigationDialog.ACTION_FLOW) {
            dexActivity.methodFlowChart(name, className, title);
        }
    }

    public void extractMethodFieldInfo(String rawName) {
        if (smaliEditor == null || rawName == null || rawName.isEmpty()) return;

        // Clean up raw name: extract clean method or field name before '(' or ':'
        String cleanName = rawName.trim();
        if (cleanName.contains("(")) {
            cleanName = cleanName.substring(0, cleanName.indexOf("("));
        } else if (cleanName.contains(":")) {
            cleanName = cleanName.substring(0, cleanName.indexOf(":"));
        }

        if (cleanName.isEmpty()) return;

        Content text = smaliEditor.getText();
        int lineCount = text.getLineCount();

        // Phase 1: Search for method declaration matching cleanName
        for (int i = 0; i < lineCount; i++) {
            String line = text.getLineString(i).trim();
            if (line.startsWith(".method") && (line.contains(" " + cleanName + "(") || line.contains(cleanName + "("))) {
                navigateTo(i, cleanName);
                return;
            }
        }

        // Phase 2: Search for field declaration matching cleanName
        for (int i = 0; i < lineCount; i++) {
            String line = text.getLineString(i).trim();
            if (line.startsWith(".field") && (line.contains(" " + cleanName + ":") || line.contains(cleanName + ":"))) {
                navigateTo(i, cleanName);
                return;
            }
        }

        // Phase 3: Fallback search if exact signature pattern didn't match
        for (int i = 0; i < lineCount; i++) {
            String line = text.getLineString(i).trim();
            if ((line.startsWith(".method") || line.startsWith(".field")) && line.contains(cleanName)) {
                navigateTo(i, cleanName);
                return;
            }
        }
    }

    private class TextActionCallback implements TextActionWindow.ItemClickCallBack {
        private final String currentClassName;
        TextActionCallback(String className) { this.currentClassName = className; }
        @Override
        public void onClickGoTo(View view, final String text) {
            Activity activity = getActivity();
            if (activity instanceof DexEliteEditorActivity) ((DexEliteEditorActivity) activity).goTo(text, currentClassName);
        }
        @Override
        public void onClickTranslate(View view, final String text) {
            if (!sharedPreferences.contains("selectedPackage")) {
                DexEditorUtil.showMessage(requireContext(), "Select a translation app first");
                showTranslationAppPicker(text);
                return;
            }
            performTranslation(text);
        }
        @Override
        public void onLongClickTranslate(View view) { showTranslationAppPicker(null); }
    }

    private void showTranslationAppPicker(final String pendingText) {
        final List<ResolveInfo> apps = UIHelper.getTranslationApps(requireContext());
        if (apps.isEmpty()) {
            Toast.makeText(requireContext(), "No translation apps found", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[apps.size()];
        for (int i = 0; i < apps.size(); i++) names[i] = apps.get(i).loadLabel(packageManager).toString();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.select_translation_app)
                .setItems(names, (d, w) -> {
                    String pkg = apps.get(w).activityInfo.packageName;
                    preferencesEditor.putString("selectedPackage", pkg).apply();
                    if (pendingText != null) performTranslation(pendingText);
                }).show();
    }

    private void performTranslation(String text) {
        String pkg = sharedPreferences.getString("selectedPackage", "");
        try {
            Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg);
            startActivity(intent);
        } catch (Exception e) {
            preferencesEditor.remove("selectedPackage").apply();
            showTranslationAppPicker(text);
        }
    }
}
