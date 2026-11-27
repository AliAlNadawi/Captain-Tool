package io.captain.tools.ui.dex.utils;

import android.Manifest;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;

import androidx.activity.result.ActivityResultLauncher;
import androidx.annotation.RequiresApi;
import androidx.core.content.ContextCompat;

import io.captain.tools.R;

public class FilePermissionManager {

    public static final int REQUEST_STORAGE_PERMISSION = 1001;
    private static boolean showingDialog = false;

    public interface PermissionCallback {
        void onPermissionGranted();
        void onPermissionDenied();
    }

    public static void checkStoragePermission(Context activity, 
                                            ActivityResultLauncher<Intent> storageLauncher, 
                                            ActivityResultLauncher<String[]> permissionLauncher, 
                                            PermissionCallback callback) {
        if (hasStoragePermission(activity)) {
            callback.onPermissionGranted();
            return;
        }
        if (showingDialog) {
            return;
        }
        showingDialog = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            showManageAllFilesDialog(activity, storageLauncher, callback);
        } else {
            showLegacyPermissionDialog(activity, permissionLauncher, callback);
        }
    }

    public static boolean hasStoragePermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        } else {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private static void showLegacyPermissionDialog(final Context activity, 
                                                 final ActivityResultLauncher<String[]> permissionLauncher, 
                                                 final PermissionCallback callback) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle("Storage Permission Required")
                .setMessage("This app needs access to your storage to function properly.")
                .setCancelable(false)
                .setPositiveButton("Grant", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        permissionLauncher.launch(new String[]{
                                Manifest.permission.READ_EXTERNAL_STORAGE,
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                        });
                        showingDialog = false;
                    }
                })
                .setNegativeButton("Exit", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        showingDialog = false;
                        callback.onPermissionDenied();
                    }
                })
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        showingDialog = false;
                    }
                })
                .show();
    }

    private static void showManageAllFilesDialog(final Context activity, 
                                               final ActivityResultLauncher<Intent> storageLauncher, 
                                               final PermissionCallback callback) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle("Full storage access required")
                .setMessage("To edit DEX files, this app needs access to all files on your device.")
                .setCancelable(false)
                .setPositiveButton("Open Settings", new DialogInterface.OnClickListener() {
                    @RequiresApi(api = Build.VERSION_CODES.R)
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                            intent.setData(Uri.parse("package:" + activity.getPackageName()));
                            storageLauncher.launch(intent);
                        } catch (Exception e) {
                            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                            intent.setData(Uri.parse("package:" + activity.getPackageName()));
                            storageLauncher.launch(intent);
                        }
                        showingDialog = false;
                    }
                })
                .setNegativeButton("Exit", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        showingDialog = false;
                        callback.onPermissionDenied();
                    }
                })
                .setOnDismissListener(new DialogInterface.OnDismissListener() {
                    @Override
                    public void onDismiss(DialogInterface dialog) {
                        showingDialog = false;
                    }
                })
                .show();
    }
}
