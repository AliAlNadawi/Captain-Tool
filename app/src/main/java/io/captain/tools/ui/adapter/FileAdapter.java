package io.captain.tools.ui.adapter;

import io.captain.tools.model.FileModel;
import io.captain.tools.R;
import io.captain.tools.util.FileUtils;
import io.captain.tools.util.UIUtils;
import com.bumptech.glide.Glide;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.xmlpull.v1.XmlPullParser;
import io.captain.tools.databinding.ItemFileBinding;
import io.captain.tools.util.SettingsManager;

public class FileAdapter extends RecyclerView.Adapter<FileAdapter.ViewHolder> {
    private final List<FileModel> files;
    private final OnFileItemClickListener listener;
    private final java.util.Set<String> selectedPaths;
    private final java.util.Set<String> modifiedPaths;
    private final android.util.LruCache<String, Bitmap> thumbnailCache;
    private final java.util.concurrent.ExecutorService thumbnailExecutor;
    private final File iconCacheDir;
    private final SettingsManager settingsManager;
    
    private String[] searchQueryTerms = new String[0];
    private float density = -1;
    private int p4, p5, p6;
    private int containerSizeDir, containerSizeFile;
    private int highlightColor = -1;
    private int folderIconSizeDp, folderTextSizeSp, verticalPaddingDp, folderColorInt, folderOpacityInt;
    private boolean isSmartIconsEnabled;
    private String highlightedPath = null;

    private static final int COLOR_ACCENT_INT = 0xFF80D8FF;
    private static final ColorStateList COLOR_ACCENT = ColorStateList.valueOf(COLOR_ACCENT_INT);
    private static final ColorStateList COLOR_TRANSPARENT = ColorStateList.valueOf(android.graphics.Color.TRANSPARENT);
    private static final ColorStateList COLOR_APKS_BG = ColorStateList.valueOf(0xFF5D4037);
    // MT Manager color constants
    private static final int COLOR_ARCHIVE_BG  = 0xFF5D4037; // Brown for ZIP/RAR/7z
    private static final int COLOR_DOCUMENT_BG = 0xFF455A64; // Blue-gray for XML/JSON/code
    private static final int COLOR_FILE_BG     = 0xFF2A2A2A; // Dark for generic files
    private static final int COLOR_FOLDER_BG   = 0xFF333333; // Dark gray for folders
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("yy-MM-dd HH:mm", Locale.US);

    public interface OnFileItemClickListener {
        void onFileClick(FileModel file, int position);
        void onFileLongClick(FileModel file, int position);
        void onIconClick(FileModel file, int position);
    }

    private java.util.List<FileModel> originalFiles;

    public FileAdapter(List<FileModel> files, java.util.Set<String> selectedPaths, java.util.Set<String> modifiedPaths, 
                       android.util.LruCache<String, Bitmap> thumbnailCache, 
                       java.util.concurrent.ExecutorService thumbnailExecutor, 
                       File iconCacheDir,
                       SettingsManager settingsManager,
                       OnFileItemClickListener listener) {
        this.files = files;
        this.originalFiles = null; // Removed ArrayList copy here, we'll sync it when needed
        this.selectedPaths = selectedPaths;
        this.modifiedPaths = modifiedPaths;
        this.thumbnailCache = thumbnailCache;
        this.thumbnailExecutor = thumbnailExecutor;
        this.iconCacheDir = iconCacheDir;
        this.settingsManager = settingsManager;
        this.listener = listener;
        
        if (settingsManager != null) {
            this.folderIconSizeDp = settingsManager.getFolderIconSize();
            this.folderTextSizeSp = settingsManager.getFolderTextSize();
            this.verticalPaddingDp = settingsManager.getVerticalPadding();
            this.folderColorInt = settingsManager.getFolderColor();
            this.folderOpacityInt = settingsManager.getFolderOpacity();
            this.isSmartIconsEnabled = settingsManager.isSmartIconsEnabled();
        } else {
            this.folderIconSizeDp = 30;
            this.folderTextSizeSp = 12;
            this.verticalPaddingDp = 10;
            this.folderColorInt = 0xFF888888;
            this.folderOpacityInt = 255;
            this.isSmartIconsEnabled = true;
        }
    }

    public void syncOriginalList() {
        this.originalFiles = new java.util.ArrayList<>(files);
    }


    public void filterLocally(String query) {
        files.clear();
        if (query.isEmpty()) {
            for (FileModel f : originalFiles) {
                if (!f.name.equals("..")) files.add(f);
            }
        } else {
            String lowerQuery = query.toLowerCase();
            for (FileModel f : originalFiles) {
                if (!f.name.equals("..") && f.name.toLowerCase().contains(lowerQuery)) files.add(f);
            }
        }
        notifyDataSetChanged();
    }

    public java.util.Set<String> getSelectedPaths() {
        return selectedPaths;
    }

    public void clearSelection() {
        selectedPaths.clear();
        notifyDataSetChanged();
    }

    public void toggleSelectAllVisible() {
        boolean allSelected = true;
        for (FileModel file : files) {
            if (!file.name.equals("..") && !selectedPaths.contains(file.path)) {
                allSelected = false;
                break;
            }
        }

        if (allSelected) {
            // Deselect all visible
            for (FileModel file : files) {
                selectedPaths.remove(file.path);
            }
        } else {
            // Select all visible
            for (FileModel file : files) {
                if (!file.name.equals("..")) {
                    selectedPaths.add(file.path);
                }
            }
        }
        notifyDataSetChanged();
    }

    public void setSearchQuery(String query) {
        // Feature disabled: We don't want to color the text, just hide non-matching items.
        this.searchQueryTerms = new String[0];
        notifyItemRangeChanged(0, getItemCount());
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ensureDimensions(parent.getContext());
        return new ViewHolder(ItemFileBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    private void ensureDimensions(android.content.Context ctx) {
        if (density == -1 || containerSizeDir == 0) {
            density = ctx.getResources().getDisplayMetrics().density;
            p4 = (int) (4 * density); 
            p5 = (int) (5 * density); 
            p6 = (int) (6 * density);
            containerSizeDir = (int) (folderIconSizeDp * density);
            containerSizeFile = (int) (28 * density);
            highlightColor = ContextCompat.getColor(ctx, R.color.colorAccent);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position, @NonNull java.util.List<Object> payloads) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position);
        } else {
            for (Object payload : payloads) {
                if ("selection".equals(payload)) {
                    FileModel file = files.get(position);
                    boolean isSelected = selectedPaths.contains(file.path);
                    holder.itemView.setSelected(isSelected);
                    if (isSelected) {
                        holder.binding.imgBadge.setVisibility(View.VISIBLE);
                        holder.binding.imgBadge.setImageResource(R.drawable.ic_add);
                        holder.binding.imgBadge.setBackgroundTintList(COLOR_ACCENT);
                    } else {
                        holder.binding.imgBadge.setVisibility(View.GONE);
                    }
                }
            }
        }
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        ensureDimensions(holder.itemView.getContext());
        
        FileModel file = files.get(position);
        // ── MT Manager: show ".." as parent navigation row ──
        if (file.name.equals("..")) {
            holder.itemView.setVisibility(View.VISIBLE);
            holder.itemView.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            holder.binding.tvFileName.setText("..");
            holder.binding.tvFilePath.setText("");
            holder.binding.imgBadge.setVisibility(View.GONE);
            holder.binding.iconContainer.setBackgroundResource(R.drawable.bg_folder_icon_dark);
            holder.binding.imgIcon.setImageResource(R.drawable.ic_folder);
            holder.binding.imgIcon.setColorFilter(0xFFBDBDBD);
            holder.binding.imgIcon.setPadding(p6, p6, p6, p6);
            holder.binding.imgIcon.setImageAlpha(255);
            holder.binding.tvFileName.setTextColor(0xFFBDBDBD);
            holder.binding.tvFileName.setTextSize(13.5f);
            holder.binding.tvFileName.setTypeface(null, android.graphics.Typeface.NORMAL);
            holder.binding.tvFilePath.setTextColor(0xFF9E9E9E);
            holder.itemView.setBackgroundResource(R.drawable.bg_file_item_selector);
            holder.itemView.setTag(file.path);
            holder.itemView.setOnClickListener(v -> {
                int pos = holder.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) listener.onFileClick(file, pos);
            });
            holder.itemView.setOnLongClickListener(v -> false);
            holder.binding.iconContainer.setOnClickListener(null);
            return;
        } else {
            holder.itemView.setVisibility(View.VISIBLE);
            holder.itemView.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Apply vertical padding from settings
        String name = file.name;
        
        boolean isAppFolder = file.isDirectory && name.equals(io.captain.tools.util.Config.APP_FOLDER_NAME) && 
                file.path.equals(new File(android.os.Environment.getExternalStorageDirectory(), io.captain.tools.util.Config.APP_FOLDER_NAME).getAbsolutePath());
        
        if (isAppFolder) name = io.captain.tools.util.Config.APP_FOLDER_DISPLAY;

        // Reset default states
        holder.itemView.setTag(file.path);
        holder.binding.imgBadge.setVisibility(View.GONE);
        holder.binding.imgIcon.setColorFilter(null);
        holder.binding.imgIcon.setImageAlpha(255); // Reset alpha
        holder.binding.imgIcon.setPadding(p5, p5, p5, p5);
        holder.binding.iconContainer.setBackgroundTintList(COLOR_TRANSPARENT);
        holder.binding.tvFileName.setTextColor(ContextCompat.getColor(holder.itemView.getContext(), R.color.text_primary));
        holder.binding.tvFilePath.setTextColor(ContextCompat.getColor(holder.itemView.getContext(), R.color.text_secondary));

        // MT Manager Style Professional Flash Highlight
        if (file.isHighlighted) {
            file.isHighlighted = false;
            int startColor = 0x6610B981; // 40% opacity of brand green
            int endColor = 0x00000000;
            
            holder.itemView.setBackgroundColor(startColor);
            android.animation.ValueAnimator anim = android.animation.ValueAnimator.ofObject(
                    new android.animation.ArgbEvaluator(), startColor, endColor);
            anim.setDuration(1200); // Professional slow fade
            anim.setInterpolator(new android.view.animation.DecelerateInterpolator());
            anim.addUpdateListener(animation -> {
                if (holder.getAdapterPosition() != RecyclerView.NO_POSITION) {
                    holder.itemView.setBackgroundColor((int) animation.getAnimatedValue());
                }
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(android.animation.Animator animation) {
                    if (holder.getAdapterPosition() != RecyclerView.NO_POSITION) {
                        holder.itemView.setBackgroundResource(R.drawable.bg_file_item_selector);
                    }
                }
            });
            anim.start();
        } else {
            holder.itemView.setBackgroundResource(R.drawable.bg_file_item_selector);
        }

        // Search Highlight
        if (searchQueryTerms.length > 0 && !name.equals("..")) {
            SpannableString spannable = new SpannableString(name);
            String lowerName = name.toLowerCase();
            for (String term : searchQueryTerms) {
                if (term.isEmpty()) continue;
                int start = lowerName.indexOf(term);
                while (start != -1) {
                    spannable.setSpan(new ForegroundColorSpan(highlightColor), start, start + term.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    start = lowerName.indexOf(term, start + term.length());
                }
            }
            holder.binding.tvFileName.setText(spannable);
        } else {
            holder.binding.tvFileName.setText(name);
        }

        // Selection
        boolean isSelected = selectedPaths.contains(file.path);
        holder.itemView.setSelected(isSelected);
        if (isSelected) {
            holder.binding.imgBadge.setVisibility(View.VISIBLE);
            holder.binding.imgBadge.setImageResource(R.drawable.ic_add);
            holder.binding.imgBadge.setBackgroundTintList(COLOR_ACCENT);
        }

        if (file.isDirectory) {
            // Apply custom size for folders
            if (holder.binding.iconContainer.getLayoutParams().width != containerSizeDir) {
                holder.binding.iconContainer.getLayoutParams().width = containerSizeDir;
                holder.binding.iconContainer.getLayoutParams().height = containerSizeDir;
            }
            
            holder.binding.imgIcon.setTag(file.path); // CRITICAL: Set tag for async loading check
            holder.binding.imgIcon.setPadding(p6, p6, p6, p6);
            holder.binding.imgIcon.setImageResource(R.drawable.ic_folder);
            holder.binding.iconContainer.setBackgroundResource(R.drawable.bg_folder_icon_dark);
            holder.binding.tvFileName.setTextSize(folderTextSizeSp);
            holder.binding.tvFileName.setTypeface(null, android.graphics.Typeface.NORMAL);
            
            if (isAppFolder) {
                holder.binding.imgIcon.setPadding(p4, p4, p4, p4);
                holder.binding.imgIcon.setImageResource(R.drawable.ic_launcher_foreground);
                holder.binding.imgIcon.setColorFilter(COLOR_ACCENT_INT);
                holder.binding.tvFileName.setTextColor(COLOR_ACCENT_INT);
                holder.binding.tvFilePath.setText(R.string.storage);
            } else if (name.equals("..")) {
                // Back folder: standard MT gray
                holder.binding.imgIcon.setColorFilter(0xFFBDBDBD);
                holder.binding.tvFilePath.setText("");
            } else if (file.path.contains("/Android/data") || file.path.contains("/Android/obb")) {
                // If it's a hidden folder even in these paths, treat as regular folder
                if (name.startsWith(".")) {
                    applyCustomFolderStyle(holder.binding.imgIcon, name, file.path);
                } else {
                    loadPackageIcon(file, holder.binding.imgIcon);
                }
                updateFolderInfo(file, holder);
            } else {
                applyCustomFolderStyle(holder.binding.imgIcon, name, file.path);
                updateFolderInfo(file, holder);
            }
        } else {
            if (holder.binding.iconContainer.getLayoutParams().width != containerSizeFile) {
                holder.binding.iconContainer.getLayoutParams().width = containerSizeFile;
                holder.binding.iconContainer.getLayoutParams().height = containerSizeFile;
            }

            setFileIcon(file, holder);
            // ── MT Manager: categorized icon background colors ──
            applyFileIconBackground(file.name.toLowerCase(), holder);

            // ── MT Manager subtitle: "yy-MM-dd HH:mm  size" ──
            String subtitle = buildFileSubtitle(file);
            holder.binding.tvFilePath.setText(subtitle);

            // ── MT Manager file text style: normal weight, white ──
            holder.binding.tvFileName.setTextSize(13.5f);
            holder.binding.tvFileName.setTypeface(null, android.graphics.Typeface.NORMAL);
            holder.binding.tvFileName.setTextColor(0xFFFFFFFF);
            if (modifiedPaths.contains(file.path)) {
                holder.binding.tvFileName.setTextColor(ContextCompat.getColor(holder.itemView.getContext(), R.color.success));
            }
            holder.itemView.setBackgroundResource(R.drawable.bg_file_item_selector);
        }

        // Accessibility improvements
        StringBuilder sb = new StringBuilder();
        sb.append(name).append(", ");
        if (file.isDirectory) {
            if (isAppFolder) sb.append(holder.itemView.getContext().getString(R.string.storage));
            else sb.append(holder.itemView.getContext().getString(R.string.folder_label));
        } else {
            sb.append(holder.itemView.getContext().getString(R.string.file_label))
              .append(", ").append(FileUtils.formatSize(file.size));
        }
        if (isSelected) sb.append(", ").append(holder.itemView.getContext().getString(R.string.selected));
        
        holder.itemView.setContentDescription(sb.toString());
        // For the selection icon container, provide a clearer action description
        String action = isSelected ? holder.itemView.getContext().getString(R.string.menu_deselect_all) 
                                 : holder.itemView.getContext().getString(R.string.menu_select_all);
        holder.binding.iconContainer.setContentDescription(action + " " + name);

        holder.itemView.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) listener.onFileClick(file, pos);
        });
        
        holder.itemView.setOnLongClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) {
                listener.onFileLongClick(file, pos);
                return true;
            }
            return false;
        });

        holder.binding.iconContainer.setOnClickListener(v -> {
            int pos = holder.getAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) listener.onIconClick(file, pos);
        });
    }

    /** MT Manager style: show last-modified date as "yy-MM-dd HH:mm" in subtitle */
    private void updateFolderInfo(FileModel file, ViewHolder holder) {
        long lastMod = file.dateModified > 0 ? file.dateModified
                : (file.realFile != null ? file.realFile.lastModified() : 0);
        if (lastMod > 0) {
            try {
                String dateStr = DATE_FMT.format(new Date(lastMod));
                holder.binding.tvFilePath.setText(dateStr);
                return;
            } catch (Exception ignored) {}
        }
        holder.binding.tvFilePath.setText("");
    }

    /** MT Manager style: archive files get brown bg, code/doc get blue-gray, others get dark */
    private void applyFileIconBackground(String lowerName, ViewHolder holder) {
        boolean isArchive = lowerName.endsWith(".zip") || lowerName.endsWith(".7z") ||
                lowerName.endsWith(".rar") || lowerName.endsWith(".tar") ||
                lowerName.endsWith(".gz") || lowerName.endsWith(".xz") ||
                lowerName.endsWith(".bz2") || lowerName.endsWith(".lz4") ||
                lowerName.contains(".tar.") || lowerName.endsWith(".apks") ||
                lowerName.endsWith(".xapk");
        boolean isDocument = lowerName.endsWith(".xml") || lowerName.endsWith(".json") ||
                lowerName.endsWith(".java") || lowerName.endsWith(".py") ||
                lowerName.endsWith(".js") || lowerName.endsWith(".html") ||
                lowerName.endsWith(".htm") || lowerName.endsWith(".css") ||
                lowerName.endsWith(".php") || lowerName.endsWith(".arsc") ||
                lowerName.endsWith(".dex") || lowerName.endsWith(".smali") ||
                lowerName.endsWith(".txt") || lowerName.endsWith(".md") ||
                lowerName.endsWith(".properties") || lowerName.endsWith(".proto");

        if (isArchive) {
            holder.binding.iconContainer.setBackgroundResource(R.drawable.bg_icon_archive);
            holder.binding.imgIcon.setPadding(p5, p5, p5, p5);
        } else if (isDocument) {
            holder.binding.iconContainer.setBackgroundResource(R.drawable.bg_icon_document);
            holder.binding.imgIcon.setPadding(p5, p5, p5, p5);
        } else {
            holder.binding.iconContainer.setBackgroundResource(R.drawable.bg_icon_container);
            holder.binding.imgIcon.setPadding(0, 0, 0, 0);
        }
    }

    /** MT Manager subtitle format: "yy-MM-dd HH:mm  size" */
    private String buildFileSubtitle(FileModel file) {
        String sizeStr = FileUtils.formatSize(file.size);
        long lastMod = file.dateModified > 0 ? file.dateModified
                : (file.realFile != null ? file.realFile.lastModified() : 0);
        if (lastMod > 0) {
            try {
                String dateStr = DATE_FMT.format(new Date(lastMod));
                return dateStr + "  " + sizeStr;
            } catch (Exception ignored) {}
        }
        return sizeStr;
    }

    private void setFileIcon(FileModel file, ViewHolder holder) {
        String name = file.name.toLowerCase();
        ImageView iv = holder.binding.imgIcon;
        iv.setTag(file.path);
        iv.setPadding(p5, p5, p5, p5);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);

        if (name.endsWith(".apk")) {
            iv.setPadding(0, 0, 0, 0); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            loadApkIcon(file, iv);
        } else if (isImageFile(name) || isVideoFile(name)) {
            iv.setPadding(0, 0, 0, 0); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Glide.with(holder.itemView.getContext()).load(file.realFile).override(128, 128).dontAnimate().into(iv);
        } else if (name.endsWith(".apks") || name.endsWith(".xapk")) {
            iv.setPadding(0, 0, 0, 0); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            loadApksIcon(file, iv);
        } else {
            int resId = R.drawable.ic_file;
            if (name.equals("androidmanifest.xml")) resId = R.drawable.ic_manifest;
            else if (name.endsWith(".xml")) resId = R.drawable.ic_xml;
            else if (name.endsWith(".arsc")) resId = R.drawable.ic_arsc_modern;
            else if (name.endsWith(".dex")) resId = R.drawable.ic_dex_modern;
            else if (name.endsWith(".json")) resId = R.drawable.ic_doc_json;
            else if (name.endsWith(".js")) resId = R.drawable.ic_doc_js;
            else if (name.endsWith(".svga")) resId = R.drawable.ic_doc_svga;
            else if (name.endsWith(".properties") || name.endsWith(".bin") || name.endsWith(".proto")) resId = R.drawable.ic_doc_config;
            else if (name.endsWith(".py")) resId = R.drawable.ic_python;
            else if (name.endsWith(".html") || name.endsWith(".htm") || name.endsWith(".css")) resId = R.drawable.ic_html;
            else if (name.endsWith(".java")) resId = R.drawable.ic_java;
            else if (name.endsWith(".php")) resId = R.drawable.ic_php;
            else if (name.endsWith(".pdf")) resId = R.drawable.ic_file_pdf;
            else if (name.endsWith(".iso")) resId = R.drawable.ic_iso;
            else if (name.endsWith(".zapk")) resId = R.drawable.ic_zapk;
            else if (name.endsWith(".txt") || name.endsWith(".md")) resId = R.drawable.ic_text_file;
            else if (name.endsWith(".mp3") || name.endsWith(".wav") || name.endsWith(".m4a")) resId = R.drawable.ic_audio_file;
            else if (name.endsWith(".zip") || name.endsWith(".7z") || name.endsWith(".rar") || name.endsWith(".tar") || 
                     name.endsWith(".gz") || name.endsWith(".xz") || name.endsWith(".bz2") || 
                     name.endsWith(".lz4") || name.contains(".tar.")) {
                resId = R.drawable.ic_zip;
            }
            iv.setImageResource(resId);
            if (resId == R.drawable.ic_file) {
                iv.setColorFilter(ContextCompat.getColor(holder.itemView.getContext(), R.color.file_icon));
            } else if (resId == R.drawable.ic_dex_modern || resId == R.drawable.ic_arsc_modern || 
                       resId == R.drawable.ic_manifest || resId == R.drawable.ic_doc_json || 
                       resId == R.drawable.ic_doc_config) {
                iv.setColorFilter(null);
            } else {
                iv.setColorFilter(null);
            }
        }
    }

    private void applyCustomFolderStyle(ImageView iv, String name, String path) {
        int color = folderColorInt;
        int alpha = folderOpacityInt;

        // Smart Icons Logic
        if (isSmartIconsEnabled) {
            String lower = name.toLowerCase();
            int iconRes = -1;
            
            if (lower.equals("dcim") || lower.equals("camera") || lower.equals("pictures") || lower.equals("photos")) {
                iconRes = R.drawable.ic_folder_images;
            } else if (lower.equals("download") || lower.equals("downloads")) {
                iconRes = R.drawable.ic_folder_downloads;
            } else if (lower.equals("music") || lower.equals("audio") || lower.equals("ringtones")) {
                iconRes = R.drawable.ic_folder_music;
            } else if (lower.equals("movies") || lower.equals("video") || lower.equals("videos")) {
                iconRes = R.drawable.ic_folder_movies;
            } else if (lower.equals("android")) {
                iconRes = R.drawable.ic_android_logo;
            } else if (lower.equals("documents") || lower.equals("doc")) {
                iconRes = R.drawable.ic_folder_docs;
            } else if (lower.equals("whatsapp") || lower.equals("telegram")) {
                iconRes = R.drawable.ic_smart_gallery;
            }

            if (iconRes != -1) {
                iv.setImageResource(iconRes);
                // System folders with smart icons can still be colored/transparent, 
                // but we don't apply the "darker shade" anymore as requested.
                iv.setColorFilter(color);
                iv.setImageAlpha(alpha);
                return;
            }
        }

        // Regular folder icon
        iv.setImageResource(R.drawable.ic_folder);

        // Hidden Folders transparency (Reduce opacity by 40% of user setting)
        if (name.startsWith(".")) {
            alpha = (int) (alpha * 0.6f);
        }

        iv.setColorFilter(color);
        iv.setImageAlpha(alpha);
    }

    private boolean isImageFile(String n) { return n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"); }
    private boolean isVideoFile(String n) { return n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm"); }

    private void loadApkIcon(FileModel file, ImageView iv) {
        String cacheKey = file.path.hashCode() + "_" + (file.realFile != null ? file.realFile.lastModified() : 0);
        
        // 1. Memory Cache
        Bitmap cached = thumbnailCache.get(cacheKey);
        if (cached != null) { iv.setImageBitmap(cached); return; }
        
        // 2. Pro-Grade Disk Cache (Instant for previously seen APKs)
        Bitmap diskCached = io.captain.tools.util.IconCacheManager.INSTANCE.getIcon(iv.getContext(), file.path);
        if (diskCached != null) {
            thumbnailCache.put(cacheKey, diskCached);
            iv.setImageBitmap(diskCached);
            return;
        }

        iv.setImageResource(R.drawable.ic_apk);
        thumbnailExecutor.execute(() -> {
            if (!file.path.equals(iv.getTag())) return;
            try {
                PackageManager pm = iv.getContext().getPackageManager();
                android.content.pm.PackageInfo info = pm.getPackageArchiveInfo(file.path, 0);
                if (info != null && info.applicationInfo != null) {
                    info.applicationInfo.sourceDir = file.path;
                    info.applicationInfo.publicSourceDir = file.path;
                    Bitmap bitmap = UIUtils.drawableToBitmap(info.applicationInfo.loadIcon(pm), 128);
                    if (bitmap != null) {
                        thumbnailCache.put(cacheKey, bitmap);
                        io.captain.tools.util.IconCacheManager.INSTANCE.saveIcon(iv.getContext(), file.path, bitmap);
                        iv.post(() -> { if (file.path.equals(iv.getTag())) iv.setImageBitmap(bitmap); });
                    }
                }
            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("FileAdapter: " + e.getMessage());
            }
        });
    }

    private void loadPackageIcon(FileModel file, ImageView iv) {
        String packageName = file.name;
        String cacheKey = "pkg_" + packageName;
        Bitmap cached = thumbnailCache.get(cacheKey);
        if (cached != null) {
            iv.setImageBitmap(cached);
            iv.setPadding(0, 0, 0, 0);
            iv.setColorFilter(null);
            return;
        }

        iv.setImageResource(R.drawable.ic_folder);
        iv.setColorFilter(folderColorInt); // Respect user choice as fallback
        iv.setPadding(p6, p6, p6, p6);

        thumbnailExecutor.execute(() -> {
            if (!file.path.equals(iv.getTag())) return;
            try {
                android.content.Context context = iv.getContext();
                PackageManager pm = context.getPackageManager();
                
                // MT Manager Logic: If it's a known package folder pattern, try loading by name
                android.content.pm.ApplicationInfo appInfo = null;
                try {
                    appInfo = pm.getApplicationInfo(packageName, 0);
                } catch (PackageManager.NameNotFoundException e) {
                    // Fallback: If not found, it might be a subfolder, keep default
                }

                if (appInfo != null) {
                    Bitmap bitmap = UIUtils.drawableToBitmap(appInfo.loadIcon(pm), 128);
                    if (bitmap != null) {
                        thumbnailCache.put(cacheKey, bitmap);
                        iv.post(() -> {
                            if (file.path.equals(iv.getTag())) {
                                iv.setImageBitmap(bitmap);
                                iv.setPadding(0, 0, 0, 0);
                                iv.setColorFilter(null);
                            }
                        });
                        return;
                    }
                }
                
                // Final fallback for folders that are not packages
                iv.post(() -> {
                    if (file.path.equals(iv.getTag())) {
                        iv.setImageResource(R.drawable.ic_folder);
                        iv.setColorFilter(folderColorInt); // Respect user choice
                        iv.setPadding(p6, p6, p6, p6);
                    }
                });

            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("FileAdapter pkg: " + e.getMessage());
            }
        });
    }

    private void loadApksIcon(FileModel file, ImageView iv) {
        String cacheKey = "apks_" + file.path.hashCode() + "_" + (file.realFile != null ? file.realFile.lastModified() : 0);
        
        // 1. Memory Cache
        Bitmap cached = thumbnailCache.get(cacheKey);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }

        iv.setImageResource(R.drawable.ic_apk);

        thumbnailExecutor.execute(() -> {
            if (!file.path.equals(iv.getTag())) return;
            
            // 2. Disk Cache
            File cachedFile = new File(iconCacheDir, cacheKey + ".png");
            if (cachedFile.exists()) {
                Bitmap bitmap = BitmapFactory.decodeFile(cachedFile.getAbsolutePath());
                if (bitmap != null) {
                    thumbnailCache.put(cacheKey, bitmap);
                    iv.post(() -> { if (file.path.equals(iv.getTag())) iv.setImageBitmap(bitmap); });
                    return;
                }
            }

            // 3. Extraction logic
            File tempApk = null;
            try {
                net.lingala.zip4j.ZipFile zip = new net.lingala.zip4j.ZipFile(file.path);
                List<net.lingala.zip4j.model.FileHeader> headers = zip.getFileHeaders();
                net.lingala.zip4j.model.FileHeader baseApkHeader = null;
                
                // Find base.apk or any apk
                for (net.lingala.zip4j.model.FileHeader header : headers) {
                    if (header.getFileName().toLowerCase().endsWith(".apk")) {
                        if (header.getFileName().toLowerCase().contains("base")) {
                            baseApkHeader = header;
                            break;
                        }
                        if (baseApkHeader == null) baseApkHeader = header;
                    }
                }

                if (baseApkHeader != null) {
                    tempApk = File.createTempFile("apks_icon_", ".apk", iv.getContext().getCacheDir());
                    zip.extractFile(baseApkHeader, tempApk.getParent(), tempApk.getName());
                    
                    PackageManager pm = iv.getContext().getPackageManager();
                    android.content.pm.PackageInfo info = pm.getPackageArchiveInfo(tempApk.getAbsolutePath(), 0);
                    if (info != null && info.applicationInfo != null) {
                        info.applicationInfo.sourceDir = tempApk.getAbsolutePath();
                        info.applicationInfo.publicSourceDir = tempApk.getAbsolutePath();
                        Bitmap bitmap = UIUtils.drawableToBitmap(info.applicationInfo.loadIcon(pm), 128);
                        
                        if (bitmap != null) {
                            // Save to Disk Cache
                            try (FileOutputStream out = new FileOutputStream(cachedFile)) {
                                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                            }
                            
                            // Save to Memory Cache
                            thumbnailCache.put(cacheKey, bitmap);
                            
                            iv.post(() -> { if (file.path.equals(iv.getTag())) iv.setImageBitmap(bitmap); });
                        }
                    }
                }
            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("loadApksIcon error: " + e.getMessage());
            } finally {
                if (tempApk != null && tempApk.exists()) tempApk.delete();
            }
        });
    }

    public void refreshSettings() {
        if (settingsManager != null) {
            this.folderIconSizeDp = settingsManager.getFolderIconSize();
            this.folderTextSizeSp = settingsManager.getFolderTextSize();
            this.verticalPaddingDp = settingsManager.getVerticalPadding();
            this.folderColorInt = settingsManager.getFolderColor();
            this.folderOpacityInt = settingsManager.getFolderOpacity();
            this.isSmartIconsEnabled = settingsManager.isSmartIconsEnabled();
            // Force recalculation of dimensions in next bind/create
            this.density = -1;
            this.containerSizeDir = 0;
            notifyDataSetChanged();
        }
    }

    public List<FileModel> getItems() {
        return files;
    }

    public void addItem(FileModel file) {
        if (originalFiles == null) originalFiles = new java.util.ArrayList<>();
        originalFiles.add(file);
        files.add(file);
        notifyItemInserted(files.size() - 1);
    }

    @Override public int getItemCount() { return files.size(); }

    public void setHighlightedPath(String path) {
        this.highlightedPath = path;
        notifyDataSetChanged();
        
        // Remove highlight after 2.5 seconds
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            this.highlightedPath = null;
            notifyDataSetChanged();
        }, 2500);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemFileBinding binding;
        ViewHolder(@NonNull ItemFileBinding binding) { super(binding.getRoot()); this.binding = binding; }
    }
}
