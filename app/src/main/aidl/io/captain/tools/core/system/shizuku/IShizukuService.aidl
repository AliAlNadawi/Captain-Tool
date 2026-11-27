package io.captain.tools.core.system.shizuku;

import io.captain.tools.core.system.shizuku.ShizukuFileEntry;
import android.os.ParcelFileDescriptor;

interface IShizukuService {
    int getUid();
    int getPid();
    void destroy();

    // Filesystem Operations
    List<ShizukuFileEntry> listFiles(String path);
    boolean createDirectory(String path);
    boolean createFile(String path);
    boolean deletePath(String path);
    boolean copyFile(String source, String dest);
    boolean moveFile(String source, String dest);
    ParcelFileDescriptor openRead(String path);
    ParcelFileDescriptor openWrite(String path);
    boolean exists(String path);
    long getFileSize(String path);

    // Package Management
    int installPackage(String apkPath, int installFlags);
    int installSplitPackages(in List<String> apkPaths, int installFlags);
    boolean uninstallPackage(String packageName, boolean keepData, int userId);
    boolean setApplicationEnabled(String packageName, int newState, int userId);
    boolean clearUserData(String packageName, int userId);
    boolean clearCache(String packageName, int userId);

    // AppOps & Permissions
    boolean setAppOpMode(String packageName, int opCode, int mode);
    int getAppOpMode(String packageName, int opCode);
    boolean grantRuntimePermission(String packageName, String permission, int userId);
    boolean revokeRuntimePermission(String packageName, String permission, int userId);

    // Elevated Shell Execution
    String runShellCommand(String command);
}
