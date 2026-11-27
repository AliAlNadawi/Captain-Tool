package io.captain.tools.core.merger.utils;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.OpenableColumns;

import org.apache.commons.io.FilenameUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;

public class MergerFileUtils {

    public static File copyFileFromAssetsAndGetFile(String fileName, Context context) throws IOException {
        File destinationFile = new File(context.getFilesDir(), fileName);
        if (!destinationFile.exists())
            try (InputStream is = context.getAssets().open(fileName)) {
                copyFile(is, destinationFile);
            }
        return destinationFile;
    }

    public static File getUnusedFile(File file) {
        int i = 0;
        while (file.exists()) {
            i++;
            String fileName = file.getName();
            String extension = FilenameUtils.getExtension(fileName);
            file = new File(file.getParentFile(),
                    fileName.replace('.' + extension, "").replaceFirst("_\\d+$", "") + '_' + i + '.' + extension);
        }
        return file;
    }

    public static String getPath(Uri uri, Context context) throws IOException {
        return com.starry.FileUtils.getPath(uri, context);
    }

    public static OutputStream getOutputStream(Uri uri, Context context) throws IOException {
        File file = new File(getPath(uri, context));
        return file.exists() && file.canWrite() ? getOutputStream(file) : context.getContentResolver().openOutputStream(uri);
    }

    public static File getUnusedFile(String file) {
        return getUnusedFile(new File(file));
    }

    public static OutputStream getOutputStream(String filepath) throws IOException {
        return getOutputStream(new File(filepath));
    }

    public static void copyFile(File sourceFile, File destinationFile) throws IOException {
        try (InputStream is = getInputStream(sourceFile);
                OutputStream os = getOutputStream(destinationFile)) {
            copyFile(is, os);
        }
    }

    public static void copyFile(InputStream is, OutputStream os) throws IOException {
        if (LegacyUtils.supportsWriteExternalStorage) {
            byte[] buffer = new byte[1024];
            int length;
            while ((length = is.read(buffer)) > 0) {
                if (Thread.interrupted()) {
                    throw new IOException("Task cancelled by user");
                }
                os.write(buffer, 0, length);
            }
        } else {
            byte[] buffer = new byte[8192];
            int length;
            while ((length = is.read(buffer)) > 0) {
                if (Thread.interrupted()) {
                    throw new IOException("Task cancelled by user");
                }
                os.write(buffer, 0, length);
            }
        }
    }

    public static InputStream getInputStream(File file) throws IOException {
        if (LegacyUtils.supportsFileChannel) {
            try {
                return Files.newInputStream(file.toPath(), StandardOpenOption.READ);
            } catch (Exception ignored) {
            }
        }
        return new FileInputStream(file);
    }

    public static InputStream getInputStream(String filePath) throws IOException {
        return getInputStream(new File(filePath));
    }

    public static void copyFile(InputStream is, File destinationFile) throws IOException {
        try (OutputStream os = getOutputStream(destinationFile)) {
            copyFile(is, os);
        }
    }

    public static void copyFile(File in, OutputStream os) throws IOException {
        try (InputStream is = getInputStream(in)) {
            copyFile(is, os);
        }
    }

    public static OutputStream getOutputStream(File file) throws IOException {
        if (LegacyUtils.supportsFileChannel) {
            try {
                return Files.newOutputStream(file.toPath(), java.nio.file.StandardOpenOption.CREATE,
                        StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
            } catch (Exception ignored) {
            }
        }
        return new FileOutputStream(file);
    }

    public static boolean doesNotHaveStoragePerm(Context context) {
        return Build.VERSION.SDK_INT > 22 && (LegacyUtils.supportsWriteExternalStorage
                ? context.checkSelfPermission(
                        Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_DENIED
                : !Environment.isExternalStorageManager());
    }

    public static File getMergerFolder() {
        final File mergerFolder = new File(Environment.getExternalStorageDirectory(), "CaptainTools");
        return mergerFolder.exists() || mergerFolder.mkdir() ? mergerFolder
                : new File(Environment.getExternalStorageDirectory(), "Download");
    }

    public static String getOriginalFileName(Context context, Uri uri) {
        String result = null;
        if (uri != null && uri.getScheme() != null && uri.getScheme().equals("content")) {
            try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    result = cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME));
                }
            }
        }
        if (result == null && uri != null) {
            result = uri.getPath();
            if (result != null) {
                int cut = result.lastIndexOf('/');
                if (cut != -1) result = result.substring(cut + 1);
            }
        }
        return result;
    }
}
