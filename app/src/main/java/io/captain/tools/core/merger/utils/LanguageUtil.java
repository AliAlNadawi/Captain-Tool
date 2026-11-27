package io.captain.tools.core.merger.utils;

import android.content.res.Resources;
import android.widget.TextView;

import io.captain.tools.R;
import io.captain.tools.ui.merger.ApkMergerActivity;
import com.google.android.material.textfield.TextInputLayout;

import androidx.core.widget.NestedScrollView;

public class LanguageUtil {
    public static void updateLang(Resources res, NestedScrollView settingsDialog, ApkMergerActivity context) {
        updateMain(res, context);
        updateSettingsDialog(settingsDialog, res);
    }

    public static void updateMain(Resources res, ApkMergerActivity context) {
        context.<TextView>findViewById(R.id.decodeButton).setText(res.getString(R.string.merger_merge));
        context.<TextView>findViewById(R.id.fromAppsButton).setText(res.getString(R.string.merger_select_from_installed_apps));
        context.findViewById(R.id.installButton).setContentDescription(res.getString(R.string.merger_install));
        context.findViewById(R.id.cancelButton).setContentDescription(res.getString(R.string.merger_cancel));
        context.findViewById(R.id.copyButton).setContentDescription(res.getString(R.string.merger_copy_log));
    }

    public static void updateSettingsDialog(NestedScrollView settingsDialog, Resources res) {
        ((TextView) settingsDialog.findViewById(R.id.merger_appearanceHeader)).setText(res.getString(R.string.merger_appearance));
        ((TextView) settingsDialog.findViewById(R.id.merger_mergingHeader)).setText(res.getString(R.string.merger_merging_advanced));
        ((TextView) settingsDialog.findViewById(R.id.merger_updatesHeader)).setText(res.getString(R.string.merger_updates));
        ((TextView) settingsDialog.findViewById(R.id.merger_langPicker)).setText(res.getString(R.string.merger_lang));
        ((TextView) settingsDialog.findViewById(R.id.merger_logToggle)).setText(res.getString(R.string.merger_enable_logs));
        ((TextView) settingsDialog.findViewById(R.id.merger_signToggle)).setText(res.getString(R.string.merger_sign_apk));
        ((TextView) settingsDialog.findViewById(R.id.merger_forceToggle)).setText(res.getString(R.string.merger_force));
        ((TextView) settingsDialog.findViewById(R.id.merger_updateToggle)).setText(res.getString(R.string.merger_auto_update));
        ((TextView) settingsDialog.findViewById(R.id.merger_checkUpdateNow)).setText(res.getString(R.string.merger_check_update_now));
        ((TextInputLayout) settingsDialog.findViewById(R.id.merger_suffixLayout)).setHint(res.getString(R.string.merger_suffix));
    }
}
