package io.captain.tools.ui.merger;

import static android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS;
import static io.captain.tools.core.merger.utils.LegacyUtils.aboveSdk20;
import io.captain.tools.core.merger.utils.MergerFileUtils;

import android.Manifest;
import android.animation.LayoutTransition;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.divider.MaterialDivider;
import android.annotation.SuppressLint;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import androidx.appcompat.widget.Toolbar;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.widget.NestedScrollView;

import io.captain.tools.R;
import io.captain.tools.core.merger.manager.ApkMerger;
import io.captain.tools.core.merger.utils.CompareUtils;
import io.captain.tools.core.merger.utils.DeviceSpecsUtil;
import io.captain.tools.core.merger.utils.InstallUtil;
import io.captain.tools.core.merger.utils.LanguageUtil;
import io.captain.tools.core.merger.utils.LegacyUtils;
import io.captain.tools.core.merger.utils.RunUtil;
import io.captain.tools.core.merger.utils.UpdateUtil;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textview.MaterialTextView;
import com.reandroid.Merger;
import com.reandroid.apk.ApkBundle;
import com.reandroid.utils.io.FileUtil;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.ClosedByInterruptException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.zip.Deflater;

import com.github.paul035.LocaleHelper;

/** @noinspection deprecation */
public class ApkMergerActivity extends AppCompatActivity {
    private int compressionLevel;
    private int saveMode = 0;
    private String outputFolder;
    private boolean showDialog;
    private boolean signApk;
    private boolean selectSplitsForDevice;
    private Uri splitAPKUri;
    private ArrayList<Uri> uris;
    private boolean urisAreSplitApks = true;
    private boolean criticalErrorOccurred;
    private boolean checkForUpdates;
    public String lastVerChecked;
    boolean logEnabled;
    private boolean force;
    private String lang;
    private int theme;
    private int sortMode;
    private DeviceSpecsUtil deviceSpecsUtil;
    private String pkgName;
    private String suffix;
    private boolean systemTheme;
    private boolean useZipalign;

    private Resources rss;

    public Resources getRss() {
        return rss;
    }

    private Handler handler;

    public Handler getHandler() {
        return handler;
    }

    private MyAPKLogger logger;

    public MyAPKLogger getLogger() {
        return logger;
    }

    private String openedFile;
    private List<String> splitsUnselectedInDialog;

    /** @noinspection AssignmentUsedAsCondition */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DynamicColors.applyToActivitiesIfAvailable(getApplication());
        handler = new Handler(Looper.getMainLooper());

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        SharedPreferences settings = getSharedPreferences("set", Context.MODE_PRIVATE);

        String deviceLang = Locale.getDefault().getLanguage();
        boolean zh = deviceLang.equals("zh");
        boolean supportedLang = zh || deviceLang.equals("ar") || deviceLang.equals("es")
                || deviceLang.equals("fr") || deviceLang.equals("in") || deviceLang.equals("it")
                || deviceLang.equals("pt-BR") || deviceLang.equals("ru") || deviceLang.equals("tr")
                || deviceLang.equals("uk") || deviceLang.equals("vi") || deviceLang.equals("hu")
                || deviceLang.equals("pl") || deviceLang.equals("sk") || deviceLang.equals("ko")
                || deviceLang.equals("uz") || deviceLang.equals("ja") || deviceLang.equals("de")
                || deviceLang.equals("fa");
        if(zh) {
            deviceLang = Locale.getDefault().getCountry().equals("TW") ? "zh-TW" : "zh-rCN";
        }
        lang = settings.getString("lang", supportedLang ? deviceLang : "en");
        boolean useDeviceRss = lang.equals(deviceLang);
        rss = useDeviceRss ? getResources() : LocaleHelper.setLocale(this, lang).getResources();

        boolean dark = (rss.getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        setTheme(theme = io.captain.tools.R.style.Theme_Z);

        setContentView(R.layout.merger_activity_main);

        ViewGroup mainContainer = findViewById(R.id.main);
        if (mainContainer != null) {
            LayoutTransition transition = new LayoutTransition();
            transition.setDuration(300);
            transition.enableTransitionType(LayoutTransition.CHANGING);
            mainContainer.setLayoutTransition(transition);
        }

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        if (!useDeviceRss)
            LanguageUtil.updateMain(rss, this);

        // if (theme == io.captain.tools.R.style.Theme_MyApp_Black)
        //     findViewById(R.id.main).setBackgroundColor(Color.BLACK);
        deviceSpecsUtil = new DeviceSpecsUtil(this);

        TextView logField = findViewById(R.id.logField);
        NestedScrollView scrollView = findViewById(R.id.scrollView);
        logger = new MyAPKLogger(this, logField, scrollView);

        RunUtil.runInBackground(() -> FileUtil.deleteDirectory(getCacheDir()));

        if (aboveSdk20) {
            getWindow().addFlags(FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            int transparent = Color.TRANSPARENT;
            getWindow().setNavigationBarColor(transparent);
            getWindow().setStatusBarColor(transparent);
        }

        if (!LegacyUtils.supportsWriteExternalStorage) {
            EdgeToEdge.enable(this);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                getWindow().setStatusBarContrastEnforced(true);
                getWindow().setNavigationBarContrastEnforced(true);
            }
        }

        // Fetch settings from SharedPreferences
        lastVerChecked = settings.getString("lastVerChecked", null);
        // if ((checkForUpdates = settings.getBoolean("checkForUpdates", true)))
        //    UpdateUtil.checkForUpdates(false, this);
        signApk = settings.getBoolean("signApk", true);
        force = settings.getBoolean("force", false);
        showDialog = settings.getBoolean("showDialog", false);
        selectSplitsForDevice = settings.getBoolean("selectSplitsForDevice", false);
        logEnabled = settings.getBoolean("logEnabled", true);
        saveMode = settings.getInt("saveMode", 0);
        useZipalign = settings.getBoolean("useZipalign", true);
        systemTheme = settings.getBoolean("systemTheme", true);
        sortMode = settings.getInt("sortMode", 0);
        compressionLevel = settings.getInt("compressionLevel", Deflater.DEFAULT_COMPRESSION);
        suffix = settings.getString("suffix", "_mod");
        outputFolder = settings.getString("outputFolder",
                MergerFileUtils.getMergerFolder().getPath());

        // Initialize new switches
        com.google.android.material.materialswitch.MaterialSwitch signSwitch = findViewById(io.captain.tools.R.id.switch_sign);
        signSwitch.setChecked(signApk);
        signSwitch.setOnCheckedChangeListener((v, isChecked) -> {
            signApk = isChecked;
            settings.edit().putBoolean("signApk", isChecked).apply();
        });

        com.google.android.material.materialswitch.MaterialSwitch zipalignSwitch = findViewById(io.captain.tools.R.id.switch_zipalign);
        zipalignSwitch.setChecked(useZipalign);
        zipalignSwitch.setOnCheckedChangeListener((v, isChecked) -> {
            useZipalign = isChecked;
            settings.edit().putBoolean("useZipalign", isChecked).apply();
        });

        View selectFromInstalledApps = findViewById(io.captain.tools.R.id.fromAppsButton);
        if (aboveSdk20)
            selectFromInstalledApps.setOnClickListener(this::installedAppsClickListener);
        else
            selectFromInstalledApps.setVisibility(View.GONE);

        findViewById(io.captain.tools.R.id.decodeButton).setOnClickListener(v -> {
            ((TextView) findViewById(io.captain.tools.R.id.logField)).setText("");
            ((TextView) findViewById(io.captain.tools.R.id.errorField)).setText("");
            // findViewById(R.id.emptyStateView).setVisibility(View.GONE);
            
            try {
                Class<?> explorerClass = Class.forName("io.captain.tools.ui.common.ExplorerActivity");
                Intent intent = new Intent(this, explorerClass);
                intent.putExtra("extra_mode", 1); // MODE_PICK_FILE
                intent.putExtra("extra_filter", "*/*");
                startActivityForResult(intent, 1);
            } catch (ClassNotFoundException e) {
                // Fallback to system picker if internal explorer is not found
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("*/*")
                                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                        , 1);
            }
        });

        findViewById(io.captain.tools.R.id.directInstallButton).setOnClickListener(v -> {
            if (merged != null && merged.exists()) {
                InstallUtil.installApk(this, Uri.fromFile(merged));
            }
        });

        findViewById(io.captain.tools.R.id.directSaveButton).setOnClickListener(v -> selectDirToSaveAPKOrSaveNow());

        cleanupAppFolder();

        // Check if user shared or opened file with the app.
        final Intent openIntent = getIntent();
        final String action = openIntent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            splitAPKUri = openIntent.getParcelableExtra(Intent.EXTRA_STREAM);
        } else if (Intent.ACTION_VIEW.equals(action)) {
            splitAPKUri = openIntent.getData();
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action) && openIntent.hasExtra(Intent.EXTRA_STREAM)) {
            uris = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                    ? openIntent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri.class)
                    : openIntent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (uris != null && !uris.isEmpty()) {
                final Uri uri = uris.get(0);
                String path = uri.getPath();
                if (urisAreSplitApks = TextUtils.isEmpty(path) || !path.endsWith(".apk"))
                    splitAPKUri = uri;
                else
                    process();
            }
        }
        if (splitAPKUri != null) {
            if (showDialog)
                showApkSelectionDialog();
            else
                process();
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        return super.onOptionsItemSelected(item);
    }

    public void styleAlertDialog(AlertDialog ad) {
        styleAlertDialog(ad, true);
    }

    public void styleAlertDialog(AlertDialog ad, boolean fixedHeight) {
        Window w = ad.getWindow();
        if (w != null) {
            GradientDrawable border = new GradientDrawable();
            boolean light = theme == R.style.Theme_MyApp_Light;
            border.setColor(light ? Color.WHITE : Color.BLACK); // Background color

            // Border width and color
            border.setStroke(5, rss.getColor(R.color.merger_main_500));

            border.setCornerRadius(24);
            w.setBackgroundDrawable(border);
            if (fixedHeight) {
                double m = 0.8;
                DisplayMetrics displayMetrics = rss.getDisplayMetrics();

                int height = (int) (displayMetrics.heightPixels * m);
                int width = (int) (displayMetrics.widthPixels * m);
                w.setLayout(width, height);
            }
        }
        runOnUiThread(ad::show);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (systemTheme) {
            int currentNightMode = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (currentNightMode == Configuration.UI_MODE_NIGHT_YES) {
                if(theme != R.style.Theme_Z) {
                    setTheme(theme = R.style.Theme_Z);
                    recreate();
                }
            } else if (currentNightMode == Configuration.UI_MODE_NIGHT_NO) {
                if(theme != R.style.Theme_Z) {
                    setTheme(theme = R.style.Theme_Z);
                    recreate();
                }
            }
        }
    }

    public void checkStoragePerm(int requestCode) {
        if (MergerFileUtils.doesNotHaveStoragePerm(this)) {
            getHandler()
                    .post(() -> Toast.makeText(this, rss.getString(R.string.merger_grant_storage), Toast.LENGTH_LONG).show());
            if (LegacyUtils.supportsWriteExternalStorage)
                requestPermissions(new String[] { Manifest.permission.WRITE_EXTERNAL_STORAGE }, requestCode);
            else
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName())), requestCode);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
            @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 10 && grantResults[0] == PackageManager.PERMISSION_GRANTED)
            checkUpdateAfterStoragePermission.run();
        else if (requestCode == 9 && MergerFileUtils.doesNotHaveStoragePerm(this))
            saveMode = 0;
    }

    @Override
    protected void onPause() {
        unregisterReceiver(onDownloadComplete);
        getSharedPreferences("set", Context.MODE_PRIVATE).edit()
                .putBoolean("logEnabled", logEnabled)
                .putInt("saveMode", saveMode)
                .putBoolean("showDialog", showDialog)
                .putBoolean("signApk", signApk)
                .putBoolean("force", force)
                .putBoolean("systemTheme", systemTheme)
                .putBoolean("useZipalign", useZipalign)
                .putBoolean("selectSplitsForDevice", selectSplitsForDevice)
                .putInt("theme", theme)
                .putInt("sortMode", sortMode)
                .putInt("compressionLevel", compressionLevel)
                .putBoolean("checkForUpdates", checkForUpdates)
                .putString("lang", lang)
                .putString("lastVerChecked", lastVerChecked)
                .putString("suffix", suffix)
                .putString("outputFolder", outputFolder)
                .apply();
        super.onPause();
    }

    /** @noinspection ResultOfMethodCallIgnored */
    private void cleanupAppFolder() {
        if (MergerFileUtils.doesNotHaveStoragePerm(this))
            return;
        File appFolder = new File(Environment.getExternalStorageDirectory(), "CaptainTools");
        if (!appFolder.exists())
            return;
        File[] children = appFolder.listFiles();
        if (children == null)
            return;
        if (children.length == 0)
            appFolder.delete();
        else {
            for (File child : children)
                if (child.isFile() && child.length() == 0)
                    child.delete();
            File[] remainingChildren = appFolder.listFiles();
            if (remainingChildren == null || remainingChildren.length == 0)
                appFolder.delete();
        }
    }

    @Override
    protected void onDestroy() {
        FileUtil.deleteDirectory(getCacheDir());
        cleanupAppFolder();
        super.onDestroy();
    }

    File merged;

    private enum UIState {
        SELECTION, WORKING, SUCCESS
    }

    private void updateUIState(UIState state) {
        runOnUiThread(() -> {
            View selectionCard = findViewById(R.id.decodeButton).getParent().getParent() instanceof com.google.android.material.card.MaterialCardView 
                ? (View) findViewById(R.id.decodeButton).getParent().getParent() : null;
            View optionsCard = findViewById(R.id.switch_sign).getParent().getParent() instanceof com.google.android.material.card.MaterialCardView
                ? (View) findViewById(R.id.switch_sign).getParent().getParent() : null;
            View progressArea = findViewById(R.id.progressArea);
            View successActions = findViewById(R.id.successActions);

            switch (state) {
                case SELECTION:
                    if (selectionCard != null) selectionCard.setVisibility(View.VISIBLE);
                    if (optionsCard != null) optionsCard.setVisibility(View.VISIBLE);
                    progressArea.setVisibility(View.GONE);
                    successActions.setVisibility(View.GONE);
                    break;
                case WORKING:
                    if (selectionCard != null) selectionCard.setVisibility(View.GONE);
                    if (optionsCard != null) optionsCard.setVisibility(View.GONE);
                    progressArea.setVisibility(View.VISIBLE);
                    successActions.setVisibility(View.GONE);
                    break;
                case SUCCESS:
                    if (selectionCard != null) selectionCard.setVisibility(View.GONE);
                    if (optionsCard != null) optionsCard.setVisibility(View.GONE);
                    progressArea.setVisibility(View.GONE);
                    successActions.setVisibility(View.VISIBLE);
                    break;
            }
        });
    }

    private void process() {
        // findViewById(R.id.emptyStateView).setVisibility(View.GONE);
        // findViewById(R.id.installButton).setVisibility(View.GONE);
        updateUIState(UIState.WORKING);

        ApkMerger apkMerger = new ApkMerger(this, compressionLevel, signApk, force, useZipalign);
        com.google.android.material.progressindicator.LinearProgressIndicator progressIndicator = findViewById(R.id.progressIndicator);

        new RunUtil(handler, this, null).runInBackground(() -> {
            criticalErrorOccurred = false;
            try {
                return apkMerger.process(pkgName, splitAPKUri, uris, urisAreSplitApks,
                        selectSplitsForDevice, splitsUnselectedInDialog, deviceSpecsUtil,
                        new ApkMerger.ProgressListener() {
                            @Override public void onStatusUpdate(String status) {
                                runOnUiThread(() -> ((TextView) findViewById(R.id.statusText)).setText(status));
                            }
                            @Override public void onProgress(int current, int total) {
                                runOnUiThread(() -> {
                                    if (progressIndicator != null) {
                                        progressIndicator.setIndeterminate(false);
                                        progressIndicator.setMax(total);
                                        progressIndicator.setProgress(current);
                                    }
                                });
                            }
                        });
            } catch (Exception e) {
                showError(e);
                return false;
            }
        }, () -> {
            merged = apkMerger.getMergedFile();
            pkgName = null;
            if (urisAreSplitApks)
                getHandler().post(() -> {
                    try {
                        uris.remove(0);
                        splitAPKUri = uris.get(0);
                        if (showDialog)
                            showApkSelectionDialog();
                        else
                            process();
                    } catch (IndexOutOfBoundsException | NullPointerException ignored) {
                        setUIAfterMerging(apkMerger.getSignedApkUri());
                        selectDirToSaveAPKOrSaveNow();
                    }
                });
            else {
                setUIAfterMerging(apkMerger.getSignedApkUri());
                selectDirToSaveAPKOrSaveNow();
            }
            // updateUIState is called inside setUIAfterMerging or showError
        }, true);

        // View cancelButton = findViewById(R.id.cancelButton);
        // if (cancelButton != null) {
        //     cancelButton.setVisibility(View.VISIBLE);
        //     cancelButton.setOnClickListener(v -> {
        //         RunUtil.cancelCurrentTask();
        //         updateUIState(UIState.SELECTION);
        //         logger.logMessage("Operation cancelled by user.");
        //     });
        // }
    }

    private void processOneSplitApkUri(Uri uri) {
        splitAPKUri = uri;
        if (showDialog)
            showApkSelectionDialog();
        else
            process();
    }

    public void toggleAnimation(boolean show) {
        if (show) updateUIState(UIState.WORKING);
        else updateUIState(UIState.SELECTION);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 9 && MergerFileUtils.doesNotHaveStoragePerm(this))
            saveMode = 0;
        else if (resultCode != RESULT_OK) {
            ((TextView) findViewById(R.id.logField)).setText("");
            ((TextView) findViewById(R.id.errorField)).setText("");
            cleanupAppFolder();
        } else if (data != null)
            switch (requestCode) {
                case 1:
                    // Try to get path from internal explorer first
                    String selectedPath = data.getStringExtra("selectedPath");
                    if (selectedPath != null) {
                        File file = new File(selectedPath);
                        if (file.exists()) {
                            processOneSplitApkUri(Uri.fromFile(file));
                            break;
                        }
                    }
                    
                    ArrayList<String> selectedPaths = data.getStringArrayListExtra("selectedPaths");
                    if (selectedPaths != null && !selectedPaths.isEmpty()) {
                        uris = new ArrayList<>();
                        urisAreSplitApks = !selectedPaths.get(0).endsWith(".apk");
                        for (String path : selectedPaths) {
                            uris.add(Uri.fromFile(new File(path)));
                        }
                        if (urisAreSplitApks) processOneSplitApkUri(uris.get(0));
                        else process();
                        break;
                    }

                    // Fallback to ClipData/Uri for system picker
                    ClipData clipData = data.getClipData();
                    if (clipData == null) {
                        Uri uri = data.getData();
                        if (uri == null)
                            showError("input Uri null");
                        else {
                            String uriString = uri.toString();
                            if (uriString.endsWith(".apk")) {
                                showError(rss.getString(R.string.merger_not_split, uriString));
                            } else
                                processOneSplitApkUri(uri);
                        }
                    } else {
                        // multiple files selected
                        Uri first = clipData.getItemAt(0).getUri();
                        String path = first.getPath();
                        uris = new ArrayList<>();
                        if (path != null && path.endsWith(".apk")) {
                            urisAreSplitApks = false;
                        } // else processOneSplitApkUri(first);
                        uris.add(first);
                        for (int i = 1; i < clipData.getItemCount(); i++)
                            uris.add(clipData.getItemAt(i).getUri());

                        if (urisAreSplitApks)
                            processOneSplitApkUri(first);
                        else
                            process();
                    }
                    break;
                case 2:
                    String selectedDir = data.getStringExtra("selectedPath");
                    if (selectedDir != null) {
                        // Internal explorer returned a directory
                        String filenameToUse = data.getStringExtra("selected_filename");
                        if (filenameToUse == null) {
                            if (TextUtils.isEmpty(pkgName))
                                filenameToUse = (urisAreSplitApks ? getOriginalFileName(splitAPKUri) : getNameFromNonSplitApks());
                            else {
                                filenameToUse = pkgName + suffix + ".apk";
                            }
                        }
                        
                        final File finalOutFile = MergerFileUtils.getUnusedFile(new File(selectedDir, filenameToUse));
                        
                        new RunUtil(handler, this, null).runInBackground(() -> {
                            try {
                                MergerFileUtils.copyFile(merged, finalOutFile);
                                return true;
                            } catch (Exception e) {
                                showError(e);
                                return false;
                            }
                        }, () -> {
                            if (!criticalErrorOccurred) {
                                final String success = rss.getString(R.string.merger_success_saved) + "\n" + finalOutFile.getAbsolutePath();
                                logger.logMessage(success);
                                runOnUiThread(() -> Toast.makeText(ApkMergerActivity.this, success, Toast.LENGTH_LONG).show());
                            }
                        }, true);
                        break;
                    }

                    // Fallback for system ACTION_CREATE_DOCUMENT
                    new RunUtil(handler, this, null).runInBackground(() -> {
                        try (OutputStream outputStream = getContentResolver().openOutputStream(data.getData())) {
                            MergerFileUtils.copyFile(merged, outputStream);
                            return true;
                        } catch (Exception e) {
                            showError(e);
                            return false;
                        }
                    }, () -> {
                        if (!criticalErrorOccurred) {
                            final String success = rss.getString(R.string.merger_success_saved);
                            logger.logMessage(success);
                            runOnUiThread(() -> Toast.makeText(ApkMergerActivity.this, success, Toast.LENGTH_SHORT).show());
                        }
                    }, true);
                    break;
            }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT > 32) {
            registerReceiver(onDownloadComplete, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                    Context.RECEIVER_NOT_EXPORTED);
        } else
            registerReceiver(onDownloadComplete, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
    }

    public long downloadId;
    private final BroadcastReceiver onDownloadComplete = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);

            if (id == downloadId) {
                DownloadManager.Query query = new DownloadManager.Query();
                query.setFilterById(id);
                DownloadManager downloadManager = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                try (Cursor cursor = downloadManager.query(query)) {
                    if (cursor.moveToFirst()) {
                        int columnIndex = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS);
                        if (DownloadManager.STATUS_SUCCESSFUL == cursor.getInt(columnIndex)) {
                            int columnIndex1 = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI);
                            String fileUri = cursor.getString(columnIndex1);
                            InstallUtil.installApk(ApkMergerActivity.this, Uri.parse(fileUri));
                        }
                    }
                }
            }
        }
    };

    public Runnable checkUpdateAfterStoragePermission;

    public void showApkSelectionDialog() {
        toggleAnimation(true);
        logger.logMessage(R.string.merger_searching);
        RunUtil.runInBackground(() -> {
            try {
                List<String> splits = deviceSpecsUtil.getListOfSplits(splitAPKUri);
                Collections.sort(splits, CompareUtils::compareByName);
                final int initialSize = splits.size();
                String[] apkNames = new String[initialSize + 5];
                boolean[] checkedItems = new boolean[initialSize + 5];

                apkNames[0] = rss.getString(R.string.merger_all);
                apkNames[1] = rss.getString(R.string.merger_for_device);
                apkNames[2] = rss.getString(R.string.merger_arch_for_device);
                apkNames[3] = rss.getString(R.string.merger_dpi_for_device);
                apkNames[4] = rss.getString(R.string.merger_lang_for_device);
                for (int i = 5; i < initialSize + 5; i++) {
                    apkNames[i] = splits.get(i - 5);
                    checkedItems[i] = false;
                }

                MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(ApkMergerActivity.this).setTitle(rss.getString(R.string.merger_select_splits))
                        .setMultiChoiceItems(apkNames, checkedItems, (dialog, which, isChecked) -> {
                            switch (which) {
                                case 0:
                                    // "Select All" option
                                    for (int i = 5; i < checkedItems.length; i++)
                                        ((AlertDialog) dialog).getListView().setItemChecked(i, checkedItems[i] = isChecked);
                                    break;
                                case 1:
                                    // device specs option
                                    for (int i = 5; i < checkedItems.length; i++) {
                                        ((AlertDialog) dialog).getListView().setItemChecked(i, checkedItems[i] = (isChecked
                                                && deviceSpecsUtil.shouldIncludeSplit(apkNames[i])));
                                    }
                                    boolean didNotFindAppropriateDpi = true;
                                    for (int i = 5; i < checkedItems.length; i++) {
                                        if (checkedItems[i] && apkNames[i].contains("dpi")) {
                                            didNotFindAppropriateDpi = false;
                                            break;
                                        }
                                    }
                                    if (didNotFindAppropriateDpi) {
                                        for (int i = 5; i < checkedItems.length; i++) {
                                            if (apkNames[i].contains("hdpi")) {
                                                ((AlertDialog) dialog).getListView().setItemChecked(i,
                                                        checkedItems[i] = isChecked);
                                                break;
                                            }
                                        }
                                    }
                                    break;
                                case 2:
                                    // arch for device
                                    for (int i = 5; i < checkedItems.length; i++) {
                                        if (deviceSpecsUtil.shouldIncludeArch(apkNames[i]))
                                            ((AlertDialog) dialog).getListView().setItemChecked(i,
                                                    checkedItems[i] = isChecked);
                                    }
                                    break;
                                case 3:
                                    // dpi for device
                                    for (int i = 5; i < checkedItems.length; i++) {
                                        if (deviceSpecsUtil.shouldIncludeDpi(apkNames[i]))
                                            ((AlertDialog) dialog).getListView().setItemChecked(i,
                                                    checkedItems[i] = isChecked);
                                    }
                                    boolean didNotFoundAppropriateDpi = true;
                                    for (int i = 5; i < checkedItems.length; i++) {
                                        if (checkedItems[i] && apkNames[i].contains("dpi")) {
                                            didNotFoundAppropriateDpi = false;
                                            break;
                                        }
                                    }
                                    if (didNotFoundAppropriateDpi) {
                                        for (int i = 5; i < checkedItems.length; i++) {
                                            if (apkNames[i].contains("hdpi")) {
                                                ((AlertDialog) dialog).getListView().setItemChecked(i,
                                                        checkedItems[i] = isChecked);
                                                break;
                                            }
                                        }
                                    }
                                    break;
                                case 4:
                                    // lang for device
                                    for (int i = 5; i < checkedItems.length; i++) {
                                        if (deviceSpecsUtil.shouldIncludeLang(apkNames[i]))
                                            ((AlertDialog) dialog).getListView().setItemChecked(i,
                                                    checkedItems[i] = isChecked);
                                    }
                                    break;
                                default:
                                    ListView listView = ((AlertDialog) dialog).getListView();
                                    if (!isChecked)
                                        listView.setItemChecked(0, checkedItems[0] = false); // Uncheck "Select All" if any
                                    // individual item is unchecked
                                    for (int i = 1; i <= 4; i++) {
                                        if (checkedItems[i] && !deviceSpecsUtil.shouldIncludeSplit(apkNames[which])) {
                                            listView.setItemChecked(i, checkedItems[i] = false); // uncheck device arch if
                                            // non device arch selected
                                        }
                                    }
                                    break;
                            }
                        }).setPositiveButton("OK", (dialog, which) -> {
                            for (int i = 1; i < checkedItems.length; i++) {
                                if (checkedItems[i])
                                    splits.remove(apkNames[i]);
                            }

                            if (splits.size() == initialSize) {
                                urisAreSplitApks = true; // reset
                                showError(rss.getString(R.string.merger_nothing));
                            } else {
                                splitsUnselectedInDialog = splits;
                                process();
                            }
                        }).setNegativeButton("Cancel", null);
                getHandler().post(() -> {
                    toggleAnimation(false);
                    AlertDialog alertDialog = builder.create();
                    styleAlertDialog(alertDialog);
                    // Select base.apk by default
                    // Not force include base.apk because there may be some use case where you
                    // actually need to merge other splits only
                    for (int i = 5; i < apkNames.length; i++) {
                        if (DeviceSpecsUtil.isBaseApk(apkNames[i])) {
                            alertDialog.getListView().setItemChecked(i, checkedItems[i] = true);
                            break;
                        }
                    }
                });
            } catch (Exception e) {
                toggleAnimation(false);
                showError(e);
            }
        });
    }

    private void setUIAfterMerging(Uri signedApkUri) {
        urisAreSplitApks = true; // reset
        updateUIState(UIState.SUCCESS);

        if (criticalErrorOccurred) {
            updateUIState(UIState.SELECTION); // Show cards again if error but handled
        } else {
            MaterialButton installBtn = findViewById(R.id.directInstallButton);
            if (signApk && signedApkUri != null) {
                installBtn.setVisibility(View.VISIBLE);
                installBtn.setOnClickListener(v -> InstallUtil.installApk(ApkMergerActivity.this, signedApkUri));
            } else
                installBtn.setVisibility(View.GONE);
        }
    }

    private void copyText(CharSequence text) {
        ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("log", text));
        Toast.makeText(this, rss.getString(R.string.merger_copied_log), Toast.LENGTH_SHORT).show();
    }

    public void showError(Throwable e) {
        updateUIState(UIState.SELECTION);
        if (uris != null && !uris.isEmpty()) uris.remove(0);
        
        if (e.getMessage() != null && (e.getMessage().contains("cancelled") || e.getMessage().contains("Cancelled"))) {
            return;
        }

        if (!(e instanceof ClosedByInterruptException)) {
            final String mainErr = e.getMessage() != null ? e.getMessage() : "Unknown error";

            final boolean errEmpty = TextUtils.isEmpty(mainErr);
            criticalErrorOccurred = errEmpty || !mainErr.equals(rss.getString(R.string.merger_sign_failed));

            StringBuilder stackTrace = new StringBuilder();
            if (!errEmpty) {
                stackTrace.append(mainErr);
                boolean zipError = mainErr.contains("Failed to find end record");
                if (!zipError) {
                    Uri u = splitAPKUri;
                    if (u != null) {
                        String mimeType = getContentResolver().getType(u);
                        zipError = (TextUtils.isEmpty(mimeType)
                                || (!mimeType.equals("application/zip") && !mimeType.equals("application/octet-stream")
                                && !mimeType.equals("application/vnd.apkm")));
                    }
                }

                if (zipError) {
                    stackTrace.append(" - ")
                            .append(rss.getString(R.string.merger_check_file_valid))
                            .append(rss.getString(R.string.merger_select_from_installed_apps))
                            .append('\n');
                }
            }
            if (!TextUtils.isEmpty(openedFile)) {
                stackTrace.append(openedFile).append('\n');
                openedFile = null;
            }
            for (StackTraceElement line : e.getStackTrace())
                stackTrace.append(line).append('\n');
            StringBuilder fullLog = new StringBuilder(stackTrace).append('\n')
                    .append("SDK ").append(Build.VERSION.SDK_INT).append('\n')
                    .append(rss.getString(R.string.app_name)).append(' ');
            String currentVer;
            try {
                currentVer = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception ex) {
                currentVer = "2.3.0";
            }
            fullLog.append(currentVer).append('\n')
                    .append("Storage permission granted: ")
                    .append(!MergerFileUtils.doesNotHaveStoragePerm(this))
                    .append('\n').append(((TextView) findViewById(R.id.logField)).getText());

            getHandler().post(() -> {
                View dialogView = getLayoutInflater().inflate(R.layout.merger_dialog_button_layout, null);

                ((TextView) dialogView.findViewById(R.id.errorD)).setText(stackTrace);
                styleAlertDialog(new MaterialAlertDialogBuilder(this)
                        .setTitle(mainErr)
                        .setView(dialogView)
                        .setPositiveButton(rss.getString(R.string.merger_copy_log), (dialog, which) -> {
                            copyText(fullLog);
                            dialog.dismiss();
                        })
                        .setNegativeButton(rss.getString(R.string.merger_create_issue), (dialog, which) -> {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                                    "https://github.com/CaptainTools/Modder/issues/new?title=Crash%20Report&body="
                                            + fullLog)));
                            dialog.dismiss();
                        })
                        .setNeutralButton(rss.getString(R.string.merger_cancel), (dialog, which) -> dialog.dismiss())
                        .create());
                ScrollView scrollView = dialogView.findViewById(R.id.errorView);

                ViewGroup.LayoutParams params = scrollView.getLayoutParams();
                params.height = (int) (rss.getDisplayMetrics().heightPixels * 0.5);
                scrollView.setLayoutParams(params);
            });
        }
        cleanupAppFolder();
    }

    private void showError(String err) {
        updateUIState(UIState.SELECTION);
        runOnUiThread(() -> {
            TextView errorBox = findViewById(R.id.errorField);
            errorBox.setVisibility(View.VISIBLE);
            errorBox.setText(err);
            Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
        });
    }

    public String getOriginalFileName(Uri uri) {
        String result = null;

        String scheme = uri.getScheme();
        if (!TextUtils.isEmpty(scheme) && "content".equals(scheme)) {
            ContentResolver contentResolver = getContentResolver();
            if (contentResolver != null)
                try (Cursor cursor = contentResolver.query(uri, null, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        result = cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
                    }
                }
        }

        if (TextUtils.isEmpty(result)) {
            result = uri.getPath();
            if (!TextUtils.isEmpty(result)) {
                int cut = result.lastIndexOf('/');
                if (cut != -1) {
                    result = result.substring(cut + 1);
                }
            }
        }

        logger.logMessage(openedFile = result);

        if (TextUtils.isEmpty(result)) {
            result = "file_" + System.currentTimeMillis();
        }
        try {
            return result.replaceFirst("\\.(?:zip|xapk|aspk|apk[sm])$", suffix + ".apk");
        } catch (Exception e) {
            return result + suffix + ".apk";
        }
    }

    private void selectDirToSaveAPKOrSaveNow() {
        selectDirToSaveAPKOrSaveNow(saveMode);
    }

    private void selectDirToSaveAPKOrSaveNow(int saveMode) {
        boolean askWhereToSave = saveMode == 0;
        if (askWhereToSave || MergerFileUtils.doesNotHaveStoragePerm(this)) {
            getHandler().post(() -> Toast.makeText(this, R.string.merger_merged, Toast.LENGTH_LONG).show());
            String filename;
            if (TextUtils.isEmpty(pkgName))
                filename = (urisAreSplitApks ? getOriginalFileName(splitAPKUri) : getNameFromNonSplitApks());
            else {
                String versionName;
                try {
                    versionName = " v" + getPackageManager().getPackageInfo(pkgName, 0).versionName;
                } catch (Exception ignored) {
                    versionName = "";
                }
                filename = pkgName + versionName + suffix;
            }

            try {
                Class<?> explorerClass = Class.forName("io.captain.tools.ui.common.ExplorerActivity");
                Intent intent = new Intent(this, explorerClass);
                intent.putExtra("extra_mode", 0); // MODE_PICK_DIRECTORY
                intent.putExtra("selected_filename", filename); // Pass suggested filename
                startActivityForResult(intent, 2);
            } catch (ClassNotFoundException e) {
                // Fallback to system picker
                try {
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/vnd.android.package-archive")
                            .putExtra(Intent.EXTRA_TITLE, filename), 2);
                } catch (ActivityNotFoundException ex) {
                    showError("Was not able to find Android system files app to save APK, please grant files permission to save successfully");
                    saveNow(true);
                }
            }
        } else saveNow(false);
    }

    private void saveNow(boolean notFoundCreateDocument) {
        checkStoragePerm(9);
        RunUtil.runInBackground(() -> {
                try {
                    File f;
                    String fp;
                    if (urisAreSplitApks) {
                        try {
                            fp = MergerFileUtils.getPath(splitAPKUri, ApkMergerActivity.this);
                            if (TextUtils.isEmpty(fp)
                                    || fp.startsWith("/data/")
                                    || fp.contains("/Android/data")) {
                                f = new File(outputFolder, getOriginalFileName(splitAPKUri));
                            } else
                                f = new File(fp.replaceFirst("\\.(?:zip|xapk|aspk|apk[sm])", suffix + ".apk"));
                        } catch (Exception e) {
                            f = new File(outputFolder, getOriginalFileName(splitAPKUri));
                        }
                    } else {
                        String path;

                        try {
                            path = MergerFileUtils.getPath(uris.get(0), ApkMergerActivity.this);
                            if (TextUtils.isEmpty(path))
                                fp = outputFolder + File.separator + getNameFromNonSplitApks();
                            else
                                fp = path.substring(0, path.lastIndexOf(File.separator)) + File.separator
                                        + getNameFromNonSplitApks();
                            if (TextUtils.isEmpty(fp)
                                    || fp.startsWith("/data/")
                                    || fp.contains("/Android/data")) {
                                f = new File(outputFolder, getNameFromNonSplitApks());
                            } else
                                f = new File(fp);
                        } catch (Exception e) {
                            f = new File(outputFolder, getOriginalFileName(uris.get(0)));
                        }
                    }

                    f = MergerFileUtils.getUnusedFile(f);
                    logger.logMessage(rss.getString(R.string.merger_output) + f);
                    MergerFileUtils.copyFile(merged, f);
                    if (!criticalErrorOccurred) {
                        final String success = rss.getString(R.string.merger_success_saved);
                        logger.logMessage(success);
                        runOnUiThread(() -> Toast.makeText(this, success, Toast.LENGTH_SHORT).show());
                    }
                } catch (IOException e) {
                    if(notFoundCreateDocument) {
                        showError(e);
                    } else runOnUiThread(() -> {
                        Toast.makeText(ApkMergerActivity.this, e.getMessage(), Toast.LENGTH_LONG).show();
                        selectDirToSaveAPKOrSaveNow(0);
                    });
                }
            });
    }

    private String getNameFromNonSplitApks() {
        String realName = null;
        String base = "base.apk";
        for (Uri uri : uris) {
            final String fileName = getOriginalFileName(uri);
            if (base.equals(fileName)) {
                try {
                    realName = Objects.requireNonNull(getPackageManager().getPackageArchiveInfo(
                            Objects.requireNonNull(MergerFileUtils.getPath(uri, this)), 0)).packageName;
                    break;
                } catch (NullPointerException | IOException ignored) {
                }
            } else if (!fileName.startsWith("config") && !fileName.startsWith("split")) {
                // this should hopefully be base.apk renamed to the package name
                realName = fileName;
                break;
            }
        }
        return (TextUtils.isEmpty(realName) ? "unknown" + suffix + ".apk"
                : realName.replaceFirst("\\.apk$", suffix + ".apk"));
    }

    @RequiresApi(api = Build.VERSION_CODES.LOLLIPOP)
    private void installedAppsClickListener(View v3) {
        ((TextView) findViewById(R.id.logField)).setText("");
        ((TextView) findViewById(R.id.errorField)).setText("");
        AlertDialog ad = new MaterialAlertDialogBuilder(ApkMergerActivity.this)
                .setNegativeButton(rss.getString(R.string.merger_cancel), null).create();
        PackageManager pm = getPackageManager();

        List<PackageInfo> packageInfoList = pm.getInstalledPackages(0);
        List<AppInfo> appInfoList = new ArrayList<>();

        for (PackageInfo packageInfo : packageInfoList) {
            try {
                String packageName = packageInfo.packageName;
                ApplicationInfo ai = pm.getApplicationInfo(packageName, 0);
                if (ai.splitSourceDirs != null) {
                    appInfoList.add(new AppInfo(
                            (String) pm.getApplicationLabel(ai),
                            pm.getApplicationIcon(ai),
                            packageName,
                            packageInfo.lastUpdateTime,
                            packageInfo.firstInstallTime));
                }
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        if (sortMode == 0)
            Collections.sort(appInfoList, CompareUtils::compareAppInfoByName);
        else
            Collections.sort(appInfoList, (p1, p2) -> {
                long field1 = (sortMode == 1) ? p1.lastUpdated : p1.firstInstall;
                long field2 = (sortMode == 1) ? p2.lastUpdated : p2.firstInstall;
                return Long.compare(field2, field1);
            });

        LayoutInflater layoutInflater = LayoutInflater.from(ApkMergerActivity.this);
        View dialogView = layoutInflater.inflate(R.layout.merger_dialog_search, null);

        ListView listView = dialogView.findViewById(R.id.list_view);
        final AppListArrayAdapter adapter = new AppListArrayAdapter(ApkMergerActivity.this, appInfoList, true);
        listView.setAdapter(adapter);

        listView.setOnItemClickListener((parent, view, position, id) -> {
            ad.dismiss();
            pkgName = adapter.filteredAppInfoList.get(position).packageName;
            process();
        });
        EditText searchBar = dialogView.findViewById(R.id.search_bar);

        View clearButton = dialogView.findViewById(R.id.clear_button);
        clearButton.setOnClickListener(v -> searchBar.setText(""));

        searchBar.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // No action needed here
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearButton.setVisibility(TextUtils.isEmpty(s) ? View.GONE : View.VISIBLE);
                adapter.getFilter().filter(s);
            }

            @Override
            public void afterTextChanged(Editable s) {
                // No action needed here
            }
        });

        dialogView.findViewById(R.id.filter_button).setOnClickListener(v -> {
            PopupMenu popupMenu = new PopupMenu(this, v);
            popupMenu.getMenuInflater().inflate(R.menu.merger_sort_menu, popupMenu.getMenu());

            popupMenu.setOnMenuItemClickListener(item -> {
                int itemId = item.getItemId();
                if (itemId == R.id.merger_sort_name) {
                    sortMode = 0;
                    Collections.sort(appInfoList, CompareUtils::compareAppInfoByName);
                } else if (itemId == R.id.merger_date_updated) {
                    sortMode = 1;
                    Collections.sort(appInfoList, (p1, p2) -> {
                        long field1 = p1.lastUpdated;
                        long field2 = p2.lastUpdated;
                        return Long.compare(field2, field1);
                    });
                } else {
                    sortMode = 2;
                    Collections.sort(appInfoList, (p1, p2) -> {
                        long field1 = p1.firstInstall;
                        long field2 = p2.firstInstall;
                        return Long.compare(field2, field1);
                    });
                }
                listView.setAdapter(new AppListArrayAdapter(ApkMergerActivity.this, appInfoList, true));
                return true;
            });

            popupMenu.show();
        });

        ad.setView(dialogView);
        styleAlertDialog(ad);
    }

    private void settingsButtonListener(View v) {
        BottomSheetDialog bottomSheetDialog = new BottomSheetDialog(this);
        View settingsView = LayoutInflater.from(this).inflate(R.layout.merger_settings_bottom_sheet, null);
        bottomSheetDialog.setContentView(settingsView);

        // Update translations
        LanguageUtil.updateSettingsDialog((androidx.core.widget.NestedScrollView) settingsView, rss);

        TextInputEditText suffixInput = settingsView.findViewById(R.id.merger_suffixInput);
        suffixInput.setText(suffix);
        suffixInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { suffix = s.toString(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        // MaterialButtonToggleGroup themeButtons = settingsView.findViewById(R.id.themeToggleGroup);
        // themeButtons.check(
        //         systemTheme ? R.id.merger_systemThemeButton
        //                 : theme == io.captain.tools.R.style.Theme_Z ? R.id.merger_lightThemeButton
        //                 : R.id.merger_darkThemeButton);

        // themeButtons.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
        //     if (isChecked) {
        //         systemTheme = false;
        //         if (checkedId == R.id.merger_lightThemeButton) {
        //             theme = io.captain.tools.R.style.Theme_Z;
        //         } else if (checkedId == R.id.merger_darkThemeButton) {
        //             theme = io.captain.tools.R.style.Theme_Z;
        //         } else if (checkedId == R.id.merger_blackThemeButton) {
        //             theme = io.captain.tools.R.style.Theme_Z;
        //         } else {
        //             systemTheme = true;
        //             theme = io.captain.tools.R.style.Theme_Z;
        //         }
        //         getSharedPreferences("set", Context.MODE_PRIVATE).edit().putInt("theme", theme).putBoolean("systemTheme", systemTheme).apply();
        //         setTheme(theme);
        //         recreate();
        //     }
        // });

        CompoundButton logSwitch = settingsView.findViewById(R.id.merger_logToggle);
        logSwitch.setChecked(logEnabled);
        logSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> logEnabled = isChecked);

        CompoundButton signToggle = settingsView.findViewById(R.id.merger_signToggle);
        signToggle.setChecked(signApk);
        signToggle.setOnCheckedChangeListener((buttonView, isChecked) -> signApk = isChecked);

        CompoundButton forceToggle = settingsView.findViewById(R.id.merger_forceToggle);
        forceToggle.setChecked(force);
        forceToggle.setOnCheckedChangeListener((buttonView, isChecked) -> force = isChecked);

        CompoundButton zipalignToggle = settingsView.findViewById(R.id.merger_zipalignToggle);
        zipalignToggle.setChecked(useZipalign);
        zipalignToggle.setOnCheckedChangeListener((buttonView, isChecked) -> useZipalign = isChecked);

        CompoundButton updateSwitch = settingsView.findViewById(R.id.merger_updateToggle);
        Button checkUpdateNow = settingsView.findViewById(R.id.merger_checkUpdateNow);
        updateSwitch.setChecked(checkForUpdates);
        checkUpdateNow.setVisibility(checkForUpdates ? View.GONE : View.VISIBLE);
        updateSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            checkForUpdates = isChecked;
            checkUpdateNow.setVisibility(isChecked ? View.GONE : View.VISIBLE);
        });
        checkUpdateNow.setOnClickListener(v1 -> UpdateUtil.checkForUpdates(true, this));

        AutoCompleteTextView compressionDropdown = settingsView.findViewById(R.id.merger_auto_complete_tv2);
        String[] compItems = {rss.getString(R.string.merger_default_c), "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"};
        ArrayAdapter<String> compAdapter = new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, compItems);
        compressionDropdown.setText(compItems[compressionLevel + 1], false);
        compressionDropdown.setAdapter(compAdapter);
        compressionDropdown.setOnItemClickListener((parent, view, position, id) -> compressionLevel = position - 1);

        settingsView.findViewById(R.id.merger_langPicker).setOnClickListener(v2 -> {
            String[] langs = rss.getStringArray(R.array.merger_langs);
            String[] display = rss.getStringArray(R.array.merger_langs_display);

            AlertDialog ad = new MaterialAlertDialogBuilder(ApkMergerActivity.this)
                    .setSingleChoiceItems(display, -1, (dialog, which) -> {
                        LanguageUtil.updateLang(
                                rss = LocaleHelper.setLocale(ApkMergerActivity.this, lang = langs[which]).getResources(),
                                (androidx.core.widget.NestedScrollView) settingsView, ApkMergerActivity.this);
                        dialog.dismiss();
                    }).create();
            ApkMergerActivity.this.styleAlertDialog(ad);
            ad.getListView().setAdapter(
                    new ArrayAdapter<>(ApkMergerActivity.this, android.R.layout.select_dialog_singlechoice, display));
            for (int i = 0; i < langs.length; i++)
                if (lang.equals(langs[i])) {
                    ad.getListView().setItemChecked(i, true);
                    break;
                }
        });

        bottomSheetDialog.show();
    }
}
