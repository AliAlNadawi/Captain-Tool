/*
 *  Copyright (C) 2022 github.com/REAndroid
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.reandroid;

import android.content.Context;
import android.content.Intent;
import android.content.res.Resources;
import android.net.Uri;

import android.os.Looper;
import android.text.TextUtils;

import io.captain.tools.R;
import io.captain.tools.ui.merger.MyAPKLogger;
import io.captain.tools.core.signature.SignUtil;
import io.captain.tools.ui.merger.ApkMergerActivity;
import io.captain.tools.ui.main.MainActivity;
import io.captain.tools.core.merger.utils.DeviceSpecsUtil;
import io.captain.tools.core.merger.utils.MergerFileUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.reandroid.apk.ApkBundle;
import com.reandroid.apk.ApkModule;
import com.reandroid.apk.APKLogger;
import com.reandroid.apkeditor.common.AndroidManifestHelper;
import com.reandroid.app.AndroidManifest;
import com.reandroid.archive.ArchiveFile;
import com.reandroid.archive.InputSource;
import com.reandroid.archive.ZipEntryMap;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.arsc.container.SpecTypePair;
import com.reandroid.arsc.model.ResourceEntry;
import com.reandroid.arsc.value.Entry;
import com.reandroid.arsc.value.ResValue;
import com.reandroid.arsc.value.ValueType;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class Merger {

    private File workingDirectory;
    private final Context context;
    private APKLogger logger;
    private final Resources rss;
    public Uri signedApk;
    private final int compressionLevel;

    public Merger(File workingDirectory, Context context, int compressionLevel) {
        this.workingDirectory = workingDirectory;
        this.context = context;
        this.rss = context.getResources();
        this.compressionLevel = compressionLevel;
        if (context instanceof ApkMergerActivity) {
            this.logger = ((ApkMergerActivity) context).getLogger();
        }
    }

    public void setLogger(APKLogger logger) {
        this.logger = logger;
    }

    public void setWorkingDirectory(File workingDirectory) {
        this.workingDirectory = workingDirectory;
    }

    /** @noinspection ResultOfMethodCallIgnored*/
    private void extractAndLoadFromZipFile(Uri splitAPKUri,  List<String> splitsToNotInclude, ApkBundle bundle, boolean checkSplits) throws IOException {
        // Check if already copied the file earlier to get list of splitsToNotInclude.
        long size;
        boolean notAlreadyCopied = DeviceSpecsUtil.zipFile == null;
        if (notAlreadyCopied) {
            boolean cantReadFile = MergerFileUtils.doesNotHaveStoragePerm(context);
            File inputZipFile = null;
            String path;

            if(!cantReadFile) try {
                path = MergerFileUtils.getPath(splitAPKUri, context);
                cantReadFile = TextUtils.isEmpty(path) || !((inputZipFile= new File(path)).canRead());
            } catch (Exception exception) {
                cantReadFile = true;
            }

            if (cantReadFile) {
                try(InputStream is = context.getContentResolver().openInputStream(splitAPKUri)) {
                    String originalName = MergerFileUtils.getOriginalFileName(context, splitAPKUri);
                    if (originalName == null) originalName = "temp.apk";
                    inputZipFile = new File(workingDirectory, System.currentTimeMillis() + '_' + originalName);
                    MergerFileUtils.copyFile(is, inputZipFile);
                }
            }
            size = inputZipFile.length();
            ArchiveFile zf = new ArchiveFile(inputZipFile);
            extractZipFile(zf, checkSplits, splitsToNotInclude);
            if (cantReadFile) inputZipFile.delete();
        } else {
            extractZipFile(DeviceSpecsUtil.zipFile, checkSplits, splitsToNotInclude);
            size = DeviceSpecsUtil.zipFile.size();
        }
        try {
            bundle.loadApkDirectory(workingDirectory);
        } catch (FileNotFoundException fileNotFoundException) {
            String path;
            try {
                path = MergerFileUtils.getPath(splitAPKUri, context);
            } catch (Exception exception) {
                path = MergerFileUtils.getOriginalFileName(context, splitAPKUri);
                if (path == null) path = "unknown";
            }
            throw(new IOException(fileNotFoundException.getMessage() + " file " + splitAPKUri + ' ' + path + ' ' + (notAlreadyCopied ? "size" : "length") +' ' + size, fileNotFoundException));
        }
    }

    private void extractZipFile(ArchiveFile zf, boolean checkSplits, List<String> splitsToNotInclude) throws IOException {
        for(InputSource archiveEntry : zf.getInputSources()) {
            String name = archiveEntry.getName();
            if (name.endsWith(".apk")) {
                if ((checkSplits && splitsToNotInclude.contains(name))) {
                    if (logger != null) logger.logMessage(rss.getString(R.string.merger_skipping) + name + rss.getString(R.string.merger_unselected));
                }
                else try (InputStream is = archiveEntry.openStream()) {
                    File outputFile = new File(workingDirectory, name);
                    if (outputFile.getCanonicalPath().startsWith(workingDirectory.getCanonicalPath() + File.separator)) {
                        File parentDir = outputFile.getParentFile();
                        if (parentDir != null && !parentDir.exists()) {
                            parentDir.mkdirs();
                        }
                        MergerFileUtils.copyFile(is, outputFile);
                    } else {
                        if (logger != null) logger.logMessage("Skipped invalid path: " + name);
                    }
                }
            } else if (logger != null) logger.logMessage(rss.getString(R.string.merger_skipping) + name + rss.getString(R.string.merger_not_apk));
        }
        zf.close();
    }

    public File run(ApkBundle bundle, boolean signApk, boolean force) throws Exception {
        if (logger != null) logger.logMessage("Found modules: " + bundle.getApkModuleList().size());
        final boolean[] sign = {signApk};
        File[] splits = workingDirectory.listFiles();
        if (splits != null) {
            for(File split : splits) {
                String splitName = split.getName();
                String arch = null;
                String var = "x86";
                if(splitName.contains(var)) arch = var;
                else if(splitName.contains(var = "x86_64") || splitName.contains("x86-64") || splitName.contains("x64")) arch = var;
                else if(splitName.contains("arm64")) arch = "arm64-v8a";
                else if(splitName.contains("v7a") || splitName.contains("arm7")) arch = "armeabi-v7a";
                if(arch != null) try (ApkModule zf = ApkModule.loadApkFile(split, splitName)) {
                    if (zf.containsFile("lib" + File.separator + arch + File.separator + "libpairipcore.so")) {
                        if (context instanceof ApkMergerActivity) {
                            ApkMergerActivity ma = (ApkMergerActivity) context;
                            final CountDownLatch latch = new CountDownLatch(1);
                            ma.getHandler().post(() ->
                                ma.runOnUiThread(new MaterialAlertDialogBuilder(ma).setTitle(rss.getString(R.string.merger_warning)).setMessage(R.string.merger_pairip_warning)
                                .setPositiveButton("OK", (dialog, which) -> {
                                    sign[0] = false;
                                    latch.countDown();
                                }).setNegativeButton(rss.getString(R.string.merger_cancel), (dialog, which) -> {
                                    ma.startActivity(new Intent(ma, MainActivity.class));
                                    ma.finishAffinity();
                                    latch.countDown();
                                }).create()::show));
                            latch.await();
                        } else {
                            sign[0] = false; // Disable signing if no activity to show warning
                        }
                        break;
                    }
                }
            }
        }
        try (ApkModule mergedModule = bundle.mergeModules(!force)) { 
            if (mergedModule.hasAndroidManifest()) {
                AndroidManifestBlock manifest = mergedModule.getAndroidManifest();
                if (logger != null) logger.logMessage(rss.getString(R.string.merger_sanitizing_manifest));

                AndroidManifestHelper.removeAttributeFromManifestById(manifest,
                        AndroidManifest.ID_requiredSplitTypes, logger);
                AndroidManifestHelper.removeAttributeFromManifestById(manifest,
                        AndroidManifest.ID_splitTypes, logger);
                AndroidManifestHelper.removeAttributeFromManifestByName(manifest,
                        AndroidManifest.NAME_splitTypes, logger);

                AndroidManifestHelper.removeAttributeFromManifestByName(manifest,
                        AndroidManifest.NAME_requiredSplitTypes, logger);
                AndroidManifestHelper.removeAttributeFromManifestByName(manifest,
                        AndroidManifest.NAME_splitTypes, logger);
                AndroidManifestHelper.removeAttributeFromManifestAndApplication(manifest,
                        AndroidManifest.ID_extractNativeLibs, logger, AndroidManifest.NAME_extractNativeLibs
                );
                AndroidManifestHelper.removeAttributeFromManifestAndApplication(manifest,
                        AndroidManifest.ID_isSplitRequired, logger,AndroidManifest.NAME_isSplitRequired
                );

                ResXmlElement application = manifest.getApplicationElement();
                List<ResXmlElement> splitMetaDataElements =
                        AndroidManifestHelper.listSplitRequired(application);
                boolean splits_removed = false;
                for (ResXmlElement meta : splitMetaDataElements) {
                    if (!splits_removed) {
                        boolean result = false;
                        ResXmlAttribute nameAttribute = meta.searchAttributeByResourceId(AndroidManifest.ID_name);
                        if (nameAttribute != null) {
                            if ("com.android.vending.splits".equals(nameAttribute.getValueAsString())) {
                                ResXmlAttribute valueAttribute = meta.searchAttributeByResourceId(
                                        AndroidManifest.ID_value);
                                if (valueAttribute == null) {
                                    valueAttribute = meta.searchAttributeByResourceId(
                                            AndroidManifest.ID_resource);
                                }
                                if (valueAttribute != null
                                        && valueAttribute.getValueType() == ValueType.REFERENCE) {
                                    if (mergedModule.hasTableBlock()) {
                                        TableBlock tableBlock = mergedModule.getTableBlock();
                                        ResourceEntry resourceEntry = tableBlock.getResource(valueAttribute.getData());
                                        if (resourceEntry != null) {
                                            ZipEntryMap zipEntryMap = mergedModule.getZipEntryMap();
                                            for (Entry entry : resourceEntry) {
                                                if (entry == null) {
                                                    continue;
                                                }
                                                ResValue resValue = entry.getResValue();
                                                if (resValue == null) {
                                                    continue;
                                                }
                                                String path = resValue.getValueAsString();
                                                if (logger != null) logger.logMessage(rss.getString(R.string.merger_removed_table_entry) + " " + path);
                                                zipEntryMap.remove(path);
                                                entry.setNull(true);
                                                SpecTypePair specTypePair = entry.getTypeBlock()
                                                        .getParentSpecTypePair();
                                                specTypePair.removeNullEntries(entry.getId());
                                            }
                                            result = true;
                                        }
                                    }
                                }
                            }
                        }
                        splits_removed = result;
                    }
                    if (logger != null) logger.logMessage("Removed-element : <" + meta.getName() + "> name=\"" + AndroidManifestBlock.getAndroidNameValue(meta) + "\"");
                    application.remove(meta);
                }
                manifest.refresh();
            }
            if (logger != null) logger.logMessage(rss.getString(R.string.merger_saving));

            File mergedAPK = new File(workingDirectory, "merged_" + System.currentTimeMillis() + ".apk");
            mergedModule.writeApk(mergedAPK);
            if (sign[0]) {
                if (logger != null) logger.logMessage(rss.getString(R.string.merger_signing));
                File outputSigned = new File(workingDirectory, System.currentTimeMillis() + "signed.apk");
                SignUtil.signDebugKey(context, mergedAPK, outputSigned);
                signedApk = androidx.core.content.FileProvider.getUriForFile(context, "io.captain.tools.provider", outputSigned);
                return outputSigned;
            } else {
                return mergedAPK;
            }
        }
    }


    public File run(Uri splitAPKUri, List<String> splitsToNotInclude, boolean signApk, boolean force) throws Exception {
        if (logger != null) logger.logMessage(rss.getString(R.string.merger_searching));
        try (ApkBundle bundle = new ApkBundle(compressionLevel)) {
            if (splitAPKUri == null) {
                try {
                    bundle.loadApkDirectory(workingDirectory);
                } catch (FileNotFoundException fileNotFoundException) {
                    if(splitsToNotInclude != null) throw(new IOException(fileNotFoundException.getMessage() + " file " + splitsToNotInclude, fileNotFoundException));
                    else throw fileNotFoundException;
                }
            }
            else {
                if (logger != null) logger.logMessage("MIME Type " + context.getContentResolver().getType(splitAPKUri));
                boolean notAlreadyCopied = DeviceSpecsUtil.zipFile == null;
                boolean checkSplits = splitsToNotInclude != null && !splitsToNotInclude.isEmpty();
                if (notAlreadyCopied) {
                        if (logger != null) logger.logMessage(splitAPKUri.getPath());
                        extractAndLoadFromZipFile(splitAPKUri, splitsToNotInclude, bundle, checkSplits);
                } else {
                    extractZipFile(DeviceSpecsUtil.zipFile, checkSplits, splitsToNotInclude);
                    try {
                        bundle.loadApkDirectory(workingDirectory);
                    } catch (FileNotFoundException fileNotFoundException) {
                        String path;
                        try {
                            path = com.starry.FileUtils.getPath(splitAPKUri, context);
                        } catch (Exception exception) {
                            path = "unknown";
                            if (context instanceof ApkMergerActivity) path = ((ApkMergerActivity) context).getOriginalFileName(splitAPKUri);
                        }
                        throw(new IOException(fileNotFoundException.getMessage() + " uri " + splitAPKUri + " file " + path, fileNotFoundException));
                    }
                }
            }
            return run(bundle, signApk, force);
        }
    }
}
