package io.captain.tools.ui.common;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.slider.Slider;
import io.captain.tools.R;

public class CustomizationActivity extends BaseActivity {

    private View previewIconContainer;
    private android.widget.ImageView previewIcon;
    private TextView previewName, tvCurrentLayoutMode;
    private LinearLayout previewItem;
    private boolean isColorsExpanded = false;

    private final int[] PRIMARY_COLORS = {
            0xFFE0E0E0, // Captain Off-White (Default)
            0xFF888888, // Gray
            0xFF795548, // Brown
            0xFF006064, // Petrol Blue
            0xFF10B981  // Emerald Captain
    };

    private final int[] EXTENDED_COLORS = {
            0xFFF44336, // Red
            0xFFFF5722, // Deep Orange
            0xFFFFC107, // Amber
            0xFFCDDC39, // Lime
            0xFF4CAF50, // Green
            0xFF009688, // Teal
            0xFF00BCD4, // Cyan
            0xFF03A9F4, // Light Blue
            0xFF3F51B5, // Indigo
            0xFF673AB7, // Deep Purple
            0xFF9E9E92, // Light Gray
            0xFF212121  // Black
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_customization);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        previewIconContainer = findViewById(R.id.previewIconContainer);
        previewIcon = findViewById(R.id.previewIcon);
        previewName = findViewById(R.id.previewName);
        previewItem = findViewById(R.id.previewItem);
        tvCurrentLayoutMode = findViewById(R.id.tvCurrentLayoutMode);

        findViewById(R.id.btnFolderIconSize).setOnClickListener(v -> showFolderIconSizeDialog());
        findViewById(R.id.btnFolderTextSize).setOnClickListener(v -> showFolderTextSizeDialog());
        findViewById(R.id.btnLayoutMode).setOnClickListener(v -> showLayoutModeDialog());

        setupPaddingSlider();
        setupOpacitySlider();
        setupSmartIconsSwitch();
        setupColorPickers();
        setupExpandButton();
        updatePreview();
    }

    private void setupExpandButton() {
        com.google.android.material.button.MaterialButton btn = findViewById(R.id.btnExpandColors);
        View grid = findViewById(R.id.extendedColorGrid);
        btn.setOnClickListener(v -> {
            isColorsExpanded = !isColorsExpanded;
            grid.setVisibility(isColorsExpanded ? View.VISIBLE : View.GONE);
            btn.setIconResource(isColorsExpanded ? R.drawable.ic_back : R.drawable.ic_arrow_down);
            // Rotate button to indicate state
            btn.setRotation(isColorsExpanded ? 90f : 0f);
            
            android.transition.TransitionManager.beginDelayedTransition((android.view.ViewGroup) findViewById(R.id.colorContainer).getParent().getParent());
        });
    }

    private void setupColorPickers() {
        setupColorContainer(findViewById(R.id.colorContainer), PRIMARY_COLORS, 34);
        setupColorContainer(findViewById(R.id.extendedColorGrid), EXTENDED_COLORS, 34);
    }

    private void setupColorContainer(android.view.ViewGroup container, int[] colors, int sizeDp) {
        container.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int size = (int) (sizeDp * density);
        int margin = (int) (6 * density);
        int currentColor = settingsManager.getFolderColor();

        for (int color : colors) {
            View colorView = new View(this);
            android.view.ViewGroup.MarginLayoutParams lp;
            
            if (container instanceof android.widget.GridLayout) {
                android.widget.GridLayout.LayoutParams glp = new android.widget.GridLayout.LayoutParams();
                glp.width = size;
                glp.height = size;
                glp.setMargins(margin, margin, margin, margin);
                colorView.setLayoutParams(glp);
            } else {
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(size, size);
                llp.setMargins(margin, 0, margin, 0);
                colorView.setLayoutParams(llp);
            }
            
            android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
            gd.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            gd.setColor(color);
            gd.setStroke((int) (2 * density), currentColor == color ? 0xFFFFFFFF : 0x33FFFFFF);
            
            colorView.setBackground(gd);
            colorView.setOnClickListener(v -> {
                settingsManager.setFolderColor(color);
                setupColorPickers();
                updatePreview();
            });
            container.addView(colorView);
        }
    }

    private void setupSmartIconsSwitch() {
        com.google.android.material.materialswitch.MaterialSwitch sw = findViewById(R.id.switchSmartIcons);
        if (sw != null) {
            sw.setChecked(settingsManager.isSmartIconsEnabled());
            sw.setOnCheckedChangeListener((v, isChecked) -> {
                settingsManager.setSmartIconsEnabled(isChecked);
            });
        }
    }

    private void setupOpacitySlider() {
        Slider slider = findViewById(R.id.sliderOpacity);
        if (slider != null) {
            slider.setValue(settingsManager.getFolderOpacity());
            slider.addOnChangeListener((s, value, fromUser) -> {
                settingsManager.setFolderOpacity((int) value);
                updatePreview();
            });
        }
    }

    private void setupPaddingSlider() {
        Slider slider = findViewById(R.id.sliderPadding);
        if (slider != null) {
            slider.setValue(settingsManager.getVerticalPadding());
            slider.addOnChangeListener((s, value, fromUser) -> {
                settingsManager.setVerticalPadding((int) value);
                updatePreview();
            });
        }
    }

    private void updatePreview() {
        float density = getResources().getDisplayMetrics().density;
        if (tvCurrentLayoutMode != null) {
            tvCurrentLayoutMode.setText(settingsManager.isSinglePaneMode() ? R.string.single_pane : R.string.dual_pane);
        }
        int iconSize = (int) (settingsManager.getFolderIconSize() * density);
        if (previewIconContainer != null) {
            previewIconContainer.getLayoutParams().width = iconSize;
            previewIconContainer.getLayoutParams().height = iconSize;
            previewIconContainer.requestLayout();
        }
        if (previewName != null) previewName.setTextSize(settingsManager.getFolderTextSize());
        int padding = (int) (settingsManager.getVerticalPadding() * density);
        if (previewItem != null) previewItem.setPadding(previewItem.getPaddingLeft(), padding, previewItem.getPaddingRight(), padding);
        if (previewIcon != null) {
            previewIcon.setColorFilter(settingsManager.getFolderColor());
            previewIcon.setImageAlpha(settingsManager.getFolderOpacity());
        }
    }

    private void showFolderIconSizeDialog() {
        String[] options = { getString(R.string.size_small) + " (28dp)", getString(R.string.size_default) + " (36dp)", getString(R.string.size_large) + " (42dp)", getString(R.string.size_extra_large) + " (45dp)" };
        int[] values = {28, 36, 42, 45};
        int currentVal = settingsManager.getFolderIconSize();
        int current = 1;
        for (int i = 0; i < values.length; i++) if (values[i] == currentVal) { current = i; break; }
        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog).setTitle(R.string.folder_icon_size).setSingleChoiceItems(options, current, (dialog, which) -> {
            settingsManager.setFolderIconSize(values[which]);
            updatePreview();
            dialog.dismiss();
        }).show();
    }

    private void showFolderTextSizeDialog() {
        String[] options = { getString(R.string.size_small) + " (10sp)", getString(R.string.size_default) + " (12sp)", getString(R.string.size_large) + " (14sp)", getString(R.string.size_extra_large) + " (16sp)" };
        int[] values = {10, 12, 14, 16};
        int currentVal = settingsManager.getFolderTextSize();
        int current = 1;
        for (int i = 0; i < values.length; i++) if (values[i] == currentVal) { current = i; break; }
        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog).setTitle(R.string.folder_text_size).setSingleChoiceItems(options, current, (dialog, which) -> {
            settingsManager.setFolderTextSize(values[which]);
            updatePreview();
            dialog.dismiss();
        }).show();
    }

    private void showLayoutModeDialog() {
        String[] options = { getString(R.string.dual_pane), getString(R.string.single_pane) };
        int current = settingsManager.isSinglePaneMode() ? 1 : 0;
        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog).setTitle(R.string.layout_mode).setSingleChoiceItems(options, current, (dialog, which) -> {
            boolean isSingle = (which == 1);
            if (isSingle != settingsManager.isSinglePaneMode()) {
                settingsManager.setSinglePaneMode(isSingle);
                updatePreview();
                showRestartDialog();
            }
            dialog.dismiss();
        }).show();
    }
}
