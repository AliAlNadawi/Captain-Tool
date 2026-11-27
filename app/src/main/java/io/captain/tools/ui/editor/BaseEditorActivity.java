package io.captain.tools.ui.editor;

import android.app.Dialog;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import io.github.rosemoe.sora.widget.CodeEditor;
import io.github.rosemoe.sora.widget.EditorSearcher;

import java.util.ArrayList;
import java.util.List;

import io.captain.tools.R;
import io.captain.tools.ui.common.BaseActivity;

/**
 * Base class for all code editors (XML, Text).
 * Consolidates common logic for search, navigation, and state management.
 */
public abstract class BaseEditorActivity extends BaseActivity {

    protected CodeEditor editor;
    protected View editorLoading;
    protected View searchNavBar;
    protected TextView tvMatchIndicator;

    protected String originalText = "";
    protected final List<Dialog> activeDialogs = new ArrayList<>();

    protected List<Integer> matchLines = new ArrayList<>();
    protected int currentMatchIndex = -1;
    protected String searchKeyword;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    protected void initBaseEditorViews() {
        editor = findViewById(R.id.editor);
        editorLoading = findViewById(R.id.editorLoading);
        searchNavBar = findViewById(R.id.searchNavBar);
        tvMatchIndicator = findViewById(R.id.tvMatchIndicator);
        
        io.captain.tools.util.ZLog.d("initBaseEditorViews: editor=" + editor);

        if (findViewById(R.id.btnPrevMatch) != null) {
            findViewById(R.id.btnPrevMatch).setOnClickListener(v -> navigateSearch(-1));
        }
        if (findViewById(R.id.btnNextMatch) != null) {
            findViewById(R.id.btnNextMatch).setOnClickListener(v -> navigateSearch(1));
        }
        if (findViewById(R.id.btnCloseSearchNav) != null) {
            findViewById(R.id.btnCloseSearchNav).setOnClickListener(v -> closeSearch());
        }
    }

    protected abstract boolean isModified();

    protected abstract void onSaveRequested();

    protected void closeSearch() {
        if (searchNavBar != null) searchNavBar.setVisibility(View.GONE);
        try {
            if (editor != null) editor.getSearcher().stopSearch();
            currentMatchIndex = -1;
            if (matchLines != null) matchLines.clear();
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("Error stopping search: " + e.getMessage());
        }
    }

    protected void navigateSearch(int direction) {
        if (matchLines == null || matchLines.isEmpty()) return;

        int total = matchLines.size();
        if (direction > 0) {
            currentMatchIndex = (currentMatchIndex + 1) % total;
        } else {
            currentMatchIndex = (currentMatchIndex - 1 + total) % total;
        }

        int targetLine = matchLines.get(currentMatchIndex);

        if (tvMatchIndicator != null) {
            tvMatchIndicator.setText(getString(R.string.match_indicator, currentMatchIndex + 1, total));
        }

        scrollToLineSmart(targetLine - 1);

        try {
            editor.getSearcher().gotoNext();
        } catch (Exception e) {
            io.captain.tools.util.ZLog.e("Error in navigateSearch: " + e.getMessage());
        }
    }

    protected void scrollToLineSmart(int lineToScroll) {
        if (editor == null) return;
        
        // Safety Check: Verify line count
        if (editor.getText().getLineCount() <= lineToScroll) {
            editor.postDelayed(() -> scrollToLineSmart(lineToScroll), 100);
            return;
        }

        int col = 0;
        int len = 0;
        if (searchKeyword != null && !searchKeyword.isEmpty()) {
            String lineText = editor.getText().getLine(lineToScroll).toString();
            try {
                String regex = searchKeyword.contains("|") ? searchKeyword : java.util.regex.Pattern.quote(searchKeyword);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile(regex, java.util.regex.Pattern.CASE_INSENSITIVE).matcher(lineText);
                if (m.find()) {
                    col = m.start();
                    len = m.group().length();
                }
            } catch (Exception e) {
                int idx = lineText.toLowerCase().indexOf(searchKeyword.toLowerCase());
                if (idx != -1) {
                    col = idx;
                    len = searchKeyword.length();
                }
            }
        }

        final int finalCol = col;
        final int finalLen = len;

        try {
            // SIMPLE AND ROBUST: Use jumpToLine and selection like the reference project
            editor.postDelayed(() -> {
                try {
                    int lineCount = editor.getText().getLineCount();
                    if (lineCount <= lineToScroll) return;

                    // 1. SAFE OFFSET JUMP: 
                    // Jump to a few lines below target first to force it away from the bottom edge
                    int offsetTarget = Math.min(lineToScroll + 24, lineCount - 1);
                    editor.jumpToLine(offsetTarget);
                    
                    // 2. Final jump to the target line
                    editor.jumpToLine(lineToScroll);

                    // 3. Select the keyword if found
                    int endCol = editor.getText().getColumnCount(lineToScroll);
                    if (finalLen > 0 && (finalCol + finalLen) <= endCol) {
                        // SELECT the keyword with handles (blue handles will appear)
                        editor.setSelectionRegion(lineToScroll, finalCol, lineToScroll, finalCol + finalLen);
                        // ENSURE the selection is visible (scrolls horizontally if needed)
                        editor.ensurePositionVisible(lineToScroll, finalCol);
                    } else {
                        editor.setSelectionRegion(lineToScroll, 0, lineToScroll, 0);
                    }
                    
                    editor.hideEditorWindows();
                } catch (Exception e) {
                    io.captain.tools.util.ZLog.e("Error in jump: " + e.getMessage());
                }
            }, 100);
        } catch (Exception e) {
            editor.setSelection(lineToScroll, col);
            editor.ensureSelectionVisible();
        }
    }

    protected void showExitConfirmationDialog() {
        new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.save_changes_title)
                .setMessage(R.string.save_confirm_message)
                .setPositiveButton(R.string.save_and_exit, (d, w) -> onSaveRequested())
                .setNegativeButton(R.string.exit_directly, (d, w) -> finish())
                .setNeutralButton(R.string.cancel, null)
                .show();
    }

    protected void showGoToLineDialog() {
        GoToLineDialogFragment dialog = new GoToLineDialogFragment();
        dialog.setOnGoToLineListener(line -> {
            if (editor != null) {
                int totalLines = editor.getText().getLineCount();
                int target = Math.max(0, Math.min(line - 1, totalLines - 1));
                editor.setSelection(target, 0);
                editor.ensureSelectionVisible();
            }
        });
        dialog.show(getSupportFragmentManager(), "goto_line");
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_editor, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            onBackPressed();
            return true;
        } else if (id == R.id.action_save) {
            onSaveRequested();
            return true;
        /*} else if (id == R.id.action_goto) {
            showGoToLineDialog();
            return true;*/
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        for (Dialog d : activeDialogs) {
            if (d != null && d.isShowing()) d.dismiss();
        }
        activeDialogs.clear();
        super.onDestroy();
    }
}
