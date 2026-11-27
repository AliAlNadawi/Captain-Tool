package io.captain.tools.ui.common;

import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.lifecycle.LifecycleOwner;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.viewpager2.widget.ViewPager2;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import io.captain.tools.R;
import io.captain.tools.core.video.ReelsRecommendationManager;
import io.captain.tools.ui.video.VideoReelAdapter;

public class VideoViewerActivity extends AppCompatActivity {

    private ViewPager2 viewPager;
    private VideoReelAdapter adapter;
    private List<String> videoPaths;
    private int currentIndex;

    private ExoPlayer currentPlayer;
    private PlayerView currentPlayerView;
    
    private View viewLockTouch;
    private ImageButton btnUnlock, btnMute;
    
    private GestureDetector gestureDetector;
    private ScaleGestureDetector scaleGestureDetector;
    
    private final Handler hideHandler = new Handler(Looper.getMainLooper());
    
    private boolean isLocked = false;
    private boolean isReelsMode = true;

    private boolean isSpeedingUp = false;
    private boolean wasSpeedingBeforeUp = false;
    
    // Recommendation tracking
    private boolean reported50 = false;
    private boolean reported100 = false;
    private float originalSpeed = 1.0f;
    private View layoutSpeedLeft, layoutSpeedRight;

    private float startX, startY;
    private boolean isLongPressPending = false;
    private final int LONG_PRESS_TIME = 500;

    private final Runnable longPressRunnable = () -> {
        if (!isLocked && !isSpeedingUp) {
            startSpeedUp(startX);
        }
    };

    private final Runnable hideSpeedIndicatorsRunner = () -> {
        if (layoutSpeedLeft != null) layoutSpeedLeft.setVisibility(View.GONE);
        if (layoutSpeedRight != null) layoutSpeedRight.setVisibility(View.GONE);
    };

    private ReelsRecommendationManager recommendationManager;
    private long lastInteractionTimestamp = 0;
    private static final long MIN_WATCH_TIME_FOR_INTERACTION = 2000; // 2 seconds

    private AudioManager audioManager;
    private View layoutGestureOverlay;
    private ImageView imgGestureIcon;
    private TextView tvGestureValue;
    private com.opensource.svgaplayer.SVGAImageView svgaGestureView;
    private com.opensource.svgaplayer.SVGAParser svgaParser;
    private final Runnable hideGestureOverlayRunner = () -> {
        if (layoutGestureOverlay != null) layoutGestureOverlay.setVisibility(View.GONE);
    };

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        
        List<String> newPaths = intent.getStringArrayListExtra("video_list");
        int newIndex = intent.getIntExtra("current_index", 0);
        
        if (newPaths != null && !newPaths.isEmpty()) {
            videoPaths = newPaths;
            currentIndex = newIndex;
            
            if (adapter != null) {
                adapter.updatePaths(videoPaths);
                viewPager.setCurrentItem(currentIndex, false);
                adapter.playPosition(currentIndex);
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        hideSystemUI();
        
        setContentView(R.layout.activity_video_viewer);

        videoPaths = getIntent().getStringArrayListExtra("video_list");
        currentIndex = getIntent().getIntExtra("current_index", 0);

        if (videoPaths == null || videoPaths.isEmpty()) {
            String singlePath = getIntent().getStringExtra("video_path");
            if (singlePath != null) {
                videoPaths = new ArrayList<>();
                videoPaths.add(singlePath);
            }
        }

        if (videoPaths == null || videoPaths.isEmpty()) {
            Toast.makeText(this, R.string.err_video_path_missing, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        recommendationManager = new ReelsRecommendationManager(this);
        initViews();
        setupGestures();
        checkOnboarding();
        
        lastInteractionTimestamp = System.currentTimeMillis();
    }

    private void checkOnboarding() {
        android.content.SharedPreferences prefs = getSharedPreferences("video_prefs", MODE_PRIVATE);
        boolean seen = prefs.getBoolean("reels_tutorial_seen", false);
        if (!seen) {
            View layoutTutorial = findViewById(R.id.layout_tutorial);
            if (layoutTutorial != null) {
                layoutTutorial.setVisibility(View.VISIBLE);
                View imgArrow = findViewById(R.id.img_tutorial_arrow);
                android.view.animation.Animation anim = android.view.animation.AnimationUtils.loadAnimation(this, R.anim.bounce_up);
                if (imgArrow != null) imgArrow.startAnimation(anim);

                hideHandler.postDelayed(() -> {
                    layoutTutorial.setVisibility(View.GONE);
                    if (imgArrow != null) imgArrow.clearAnimation();
                }, 6000);
            }
            prefs.edit().putBoolean("reels_tutorial_seen", true).apply();
        }
    }

    private void initViews() {
        viewPager = findViewById(R.id.videoViewPager);
        viewLockTouch = findViewById(R.id.view_lock_touch);
        btnUnlock = findViewById(R.id.btn_unlock);
        layoutSpeedLeft = findViewById(R.id.layout_speed_left);
        layoutSpeedRight = findViewById(R.id.layout_speed_right);
        
        layoutGestureOverlay = findViewById(R.id.layout_gesture_overlay);
        imgGestureIcon = findViewById(R.id.img_gesture_icon);
        tvGestureValue = findViewById(R.id.tv_gesture_value);
        svgaGestureView = findViewById(R.id.svga_gesture);

        // Preload SVGA animations into RAM cache for 0ms instant playback without flicker
        io.captain.tools.util.SvgaHelper.preload(this, "svga/brightness.svga");
        io.captain.tools.util.SvgaHelper.preload(this, "svga/volume.svga");
        io.captain.tools.util.SvgaHelper.preload(this, "svga/fast_forward.svga");
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        adapter = new VideoReelAdapter(videoPaths, (position, player, binding) -> {
            if (position == viewPager.getCurrentItem()) {
                currentPlayer = player;
                currentPlayerView = binding.playerView;
                setupCurrentPlayerControls();
                updatePlayerSettings();
            }
            return null;
        });
        
        viewPager.setAdapter(adapter);
        viewPager.setOrientation(ViewPager2.ORIENTATION_VERTICAL);
        viewPager.setCurrentItem(currentIndex, false);
        
        adapter.setInteractionListener(new VideoReelAdapter.InteractionListener() {
            @Override
            public void onDeleteVideo(int position) {
                currentIndex = position;
                showDeleteConfirmation();
            }

            @Override
            public void onDismissCleanup(int position) {
                if (videoPaths != null && position < videoPaths.size()) {
                    recommendationManager.dismissCleanup(videoPaths.get(position));
                }
            }
        });
        
        adapter.setOnTouchListener(new VideoReelAdapter.OnTouchListener() {
            @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
            @Override
            public boolean onTouch(@NonNull View v, @NonNull MotionEvent event) {
                if (isLocked) {
                    return false;
                }

                if (isControllerVisible(currentPlayerView)) {
                    return false;
                }

                float x = event.getRawX();
                float y = event.getRawY();

                scaleGestureDetector.onTouchEvent(event);

                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = x;
                        startY = y;
                        isLongPressPending = true;
                        wasSpeedingBeforeUp = false;
                        hideHandler.postDelayed(longPressRunnable, LONG_PRESS_TIME);
                        gestureDetector.onTouchEvent(event);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float dx = Math.abs(x - startX);
                        float dy = Math.abs(y - startY);

                        if (isReelsMode) {
                            if (dy > 150f || dx > 150f) {
                                if (isLongPressPending) {
                                    hideHandler.removeCallbacks(longPressRunnable);
                                    isLongPressPending = false;
                                }
                                if (isSpeedingUp) {
                                    stopSpeedUp();
                                }
                                return false;
                            }
                        } else {
                            if (dy > 50f || dx > 50f) {
                                if (isLongPressPending) {
                                    hideHandler.removeCallbacks(longPressRunnable);
                                    isLongPressPending = false;
                                }
                            }
                        }

                        gestureDetector.onTouchEvent(event);
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (isLongPressPending) {
                            hideHandler.removeCallbacks(longPressRunnable);
                            isLongPressPending = false;
                        }

                        if (isSpeedingUp) {
                            stopSpeedUp();
                            wasSpeedingBeforeUp = true;
                            v.postDelayed(() -> wasSpeedingBeforeUp = false, 200);
                            return true;
                        }

                        return gestureDetector.onTouchEvent(event);
                }

                return gestureDetector.onTouchEvent(event);
            }
        });
        
        viewPager.post(() -> {
            if (adapter != null) {
                adapter.playPosition(currentIndex);
                updateCurrentPlayerReference(currentIndex);
            }
        });
        viewPager.setUserInputEnabled(true);
        
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                if (currentIndex != position) {
                    long currentTime = System.currentTimeMillis();
                    if (currentTime - lastInteractionTimestamp < MIN_WATCH_TIME_FOR_INTERACTION) {
                        recordInteraction(ReelsRecommendationManager.InteractionType.SKIP);
                    }
                }
                
                lastInteractionTimestamp = System.currentTimeMillis();

                if (adapter != null) {
                    ExoPlayer prevPlayer = adapter.getPlayer(currentIndex);
                    if (prevPlayer != null) {
                        prevPlayer.seekTo(0);
                        prevPlayer.pause();
                    }

                    currentIndex = position;
                    adapter.playPosition(position);
                    updateCurrentPlayerReference(position);
                }
            }

            @Override
            public void onPageScrollStateChanged(int state) {
                super.onPageScrollStateChanged(state);
                if (adapter != null) {
                    if (state == ViewPager2.SCROLL_STATE_DRAGGING || state == ViewPager2.SCROLL_STATE_SETTLING) {
                        adapter.hideAllControllers();
                        View tutorial = findViewById(R.id.layout_tutorial);
                        if (tutorial != null) tutorial.setVisibility(View.GONE);
                    }
                }
            }
        });

        if (btnUnlock != null) btnUnlock.setOnClickListener(v -> toggleLock(false));

        View btnExitSleep = findViewById(R.id.btn_exit_sleep_mode);
        if (btnExitSleep != null) {
            btnExitSleep.setOnClickListener(v -> exitSleepMode());
        }

        if (viewLockTouch != null) {
            viewLockTouch.setOnClickListener(v -> {
                if (isLocked && btnUnlock != null) {
                    if (btnUnlock.getVisibility() == View.VISIBLE) {
                        btnUnlock.setVisibility(View.GONE);
                        hideHandler.removeCallbacks(hideUnlockRunner);
                    } else {
                        btnUnlock.setVisibility(View.VISIBLE);
                        hideHandler.removeCallbacks(hideUnlockRunner);
                        hideHandler.postDelayed(hideUnlockRunner, 3000);
                    }
                }
            });
        }
    }

    private void updateCurrentPlayerReference(int position) {
        currentPlayer = adapter.getPlayer(position);
        io.captain.tools.databinding.ItemVideoReelBinding binding = adapter.getBinding(position);
        if (binding != null) {
            currentPlayerView = binding.playerView;
            setupCurrentPlayerControls();
            updatePlayerSettings();
            
            if (isReelsMode) hideCurrentController();
            
            if (videoPaths != null && position < videoPaths.size()) {
                String path = videoPaths.get(position);
                new Thread(() -> {
                    boolean show = recommendationManager.shouldShowCleanupBarSync(path);
                    runOnUiThread(() -> {
                        View cleanupBar = binding.getRoot().findViewById(R.id.layout_smart_cleanup);
                        if (show) {
                            cleanupBar.setVisibility(View.VISIBLE);
                            cleanupBar.setAlpha(0f);
                            cleanupBar.animate().alpha(1f).setDuration(500).start();
                            
                            cleanupBar.postDelayed(() -> {
                                if (cleanupBar.getVisibility() == View.VISIBLE) {
                                    cleanupBar.animate().alpha(0f).setDuration(500).withEndAction(() -> 
                                        cleanupBar.setVisibility(View.GONE)
                                    ).start();
                                }
                            }, 5000);
                        } else {
                            cleanupBar.setVisibility(View.GONE);
                        }
                    });
                }).start();
            }
        }
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void hideCurrentController() {
        if (currentPlayerView != null) {
            currentPlayerView.hideController();
            currentPlayerView.setControllerAutoShow(false); 
        }
    }

    private void updatePlayerSettings() {
        if (currentPlayer == null) return;
        currentPlayer.setRepeatMode(isReelsMode ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
    }

    private void setupCurrentPlayerControls() {
        if (currentPlayerView == null || currentPlayer == null) return;

        reported50 = false;
        reported100 = false;

        currentPlayer.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_ENDED) {
                    if (!reported100) {
                        recordInteraction(ReelsRecommendationManager.InteractionType.WATCH_100);
                        reported100 = true;
                    }
                }
            }

            @Override
            public void onMediaItemTransition(androidx.media3.common.MediaItem mediaItem, int reason) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    recordInteraction(ReelsRecommendationManager.InteractionType.LOOP);
                    reported50 = false;
                    reported100 = false;
                }
            }

            @Override
            public void onPositionDiscontinuity(@androidx.annotation.NonNull Player.PositionInfo oldPosition, @androidx.annotation.NonNull Player.PositionInfo newPosition, int reason) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    reported50 = false;
                    reported100 = false;
                }
            }

            @Override
            public void onEvents(@androidx.annotation.NonNull Player player, @androidx.annotation.NonNull Player.Events events) {
                if (player.getDuration() > 0) {
                    long position = player.getCurrentPosition();
                    long duration = player.getDuration();
                    float percent = (float) position / duration;

                    if (percent >= 0.5f && !reported50) {
                        recordInteraction(ReelsRecommendationManager.InteractionType.WATCH_50);
                        reported50 = true;
                    }
                    if (percent >= 0.95f && !reported100) {
                        recordInteraction(ReelsRecommendationManager.InteractionType.WATCH_100);
                        reported100 = true;
                    }
                }
            }
        });
        
        View controls = currentPlayerView.findViewById(R.id.root_controls);
        if (controls == null) return;

        TextView tvName = controls.findViewById(R.id.tv_video_name);
        if (tvName != null) tvName.setText(new File(videoPaths.get(viewPager.getCurrentItem())).getName());

        View btnBack = controls.findViewById(R.id.btn_back);
        if (btnBack != null) btnBack.setOnClickListener(v -> finish());

        View btnMenu = controls.findViewById(R.id.btn_menu);
        if (btnMenu != null) btnMenu.setOnClickListener(this::showPopupMenu);

        View btnOrientation = controls.findViewById(R.id.btn_orientation);
        if (btnOrientation != null) btnOrientation.setOnClickListener(v -> toggleOrientation());

        View btnLock = controls.findViewById(R.id.btn_lock);
        if (btnLock != null) btnLock.setOnClickListener(v -> toggleLock(true));

        View btnZoom = controls.findViewById(R.id.btn_zoom_mode);
        if (btnZoom != null) btnZoom.setOnClickListener(v -> toggleZoomMode());
        
        btnMute = controls.findViewById(R.id.btn_mute);
        if (btnMute != null) {
            updateMuteIcon();
            btnMute.setOnClickListener(v -> toggleMute());
        }

        View btnDelete = controls.findViewById(R.id.btn_delete);
        if (btnDelete != null) {
            btnDelete.setOnClickListener(v -> showDeleteConfirmation());
        }
    }

    private void showDeleteConfirmation() {
        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.delete)
                .setMessage(R.string.delete_confirm_msg)
                .setPositiveButton(R.string.delete, (dialog, which) -> deleteCurrentVideo())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void deleteCurrentVideo() {
        if (currentIndex < 0 || currentIndex >= videoPaths.size()) return;
        
        String path = videoPaths.get(currentIndex);
        File file = new File(path);
        
        if (file.exists() && file.delete()) {
            Toast.makeText(this, R.string.deleted_successfully, Toast.LENGTH_SHORT).show();
            
            videoPaths.remove(currentIndex);
            
            if (videoPaths.isEmpty()) {
                finish();
            } else {
                if (currentIndex >= videoPaths.size()) currentIndex = videoPaths.size() - 1;
                adapter.updatePaths(videoPaths);
                viewPager.setCurrentItem(currentIndex, false);
                adapter.playPosition(currentIndex);
            }
        } else {
            Toast.makeText(this, R.string.err_delete_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void toggleMute() {
        if (adapter != null) {
            adapter.setMuted(!adapter.isMuted());
            updateMuteIcon();
        }
    }

    private void updateMuteIcon() {
        if (btnMute != null && adapter != null) {
            btnMute.setImageResource(adapter.isMuted() ? R.drawable.ic_volume_off : R.drawable.ic_volume);
        }
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void toggleZoomMode() {
        if (currentPlayerView == null) return;
        int currentMode = currentPlayerView.getResizeMode();
        int nextMode;
        String modeName;

        if (currentMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
            nextMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM;
            modeName = getString(R.string.mode_zoom);
        } else if (currentMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
            nextMode = AspectRatioFrameLayout.RESIZE_MODE_FILL;
            modeName = getString(R.string.mode_stretch);
        } else {
            nextMode = AspectRatioFrameLayout.RESIZE_MODE_FIT;
            modeName = getString(R.string.mode_fit);
        }

        currentPlayerView.setResizeMode(nextMode);
        Toast.makeText(this, modeName, Toast.LENGTH_SHORT).show();
    }

    private void showPopupMenu(View view) {
        PopupMenu popup = new PopupMenu(this, view);
        popup.getMenu().add(0, 1, 0, R.string.playback_speed);
        popup.getMenu().add(0, 2, 1, R.string.share);
        
        String reelsTitle = getString(R.string.reels_mode) + (isReelsMode ? " (✓)" : "");
        popup.getMenu().add(0, 4, 3, reelsTitle);
        
        popup.getMenu().add(0, 5, 4, R.string.sleep_mode);
        popup.getMenu().add(0, 6, 5, "Picture-in-Picture (PIP)");
        popup.getMenu().add(0, 7, 6, R.string.video_equalizer);

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1) {
                showSpeedDialog();
                return true;
            } else if (id == 2) {
                shareCurrentVideo();
                return true;
            } else if (id == 4) {
                toggleReelsMode();
                return true;
            } else if (id == 5) {
                showSleepModeDialog();
                return true;
            } else if (id == 6) {
                enterPipMode();
                return true;
            } else if (id == 7) {
                showEqualizerDialog();
                return true;
            }
            return false;
        });
        popup.show();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void showEqualizerDialog() {
        if (currentPlayer != null) {
            new io.captain.tools.ui.dialog.EqualizerDialog(this, currentPlayer.getAudioSessionId()).show();
        }
    }

    private void showSleepModeDialog() {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_sleep_mode, null);
        com.google.android.material.bottomsheet.BottomSheetDialog dialog = new com.google.android.material.bottomsheet.BottomSheetDialog(this, R.style.Theme_Z_BottomSheet);
        dialog.setContentView(dialogView);

        dialogView.findViewById(R.id.cardNow).setOnClickListener(v -> {
            enableSleepMode(true);
            dialog.dismiss();
        });

        dialogView.findViewById(R.id.cardAfter).setOnClickListener(v -> {
            enableSleepMode(false);
            dialog.dismiss();
        });

        dialog.show();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void exitSleepMode() {
        io.captain.tools.core.video.SleepModeManager.INSTANCE.stop();
        io.captain.tools.core.video.SleepModeService.Companion.stop(this);
        
        View overlay = findViewById(R.id.layout_sleep_mode_overlay);
        if (overlay != null) {
            overlay.setVisibility(View.GONE);
        }
        
        if (currentPlayerView != null) {
            currentPlayerView.setControllerAutoShow(true);
            currentPlayerView.showController();
        }
        
        updatePlayerSettings();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void enableSleepMode(boolean startImmediately) {
        View overlay = findViewById(R.id.layout_sleep_mode_overlay);
        if (overlay != null) {
            overlay.setVisibility(View.VISIBLE);
        }
        
        if (currentPlayerView != null) {
            currentPlayerView.hideController();
            currentPlayerView.setControllerAutoShow(false);
        }
        
        if (startImmediately) {
            // Start logic immediately
            if (currentPlayer != null) {
                currentPlayer.setRepeatMode(Player.REPEAT_MODE_ONE);
            }
            io.captain.tools.core.video.SleepModeManager.INSTANCE.start(this, true);
        } else {
            // Wait for video end
            if (currentPlayer != null) {
                currentPlayer.addListener(new Player.Listener() {
                    @Override
                    public void onPlaybackStateChanged(int state) {
                        if (state == Player.STATE_ENDED) {
                            activateSleepModeAfterEnd(this);
                        }
                    }
                    
                    @Override
                    public void onMediaItemTransition(androidx.media3.common.MediaItem mediaItem, int reason) {
                        // Also detect if it loops before we set REPEAT_MODE_ONE
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                            activateSleepModeAfterEnd(this);
                        }
                    }
                });
            } else {
                // Fallback if player is null
                io.captain.tools.core.video.SleepModeManager.INSTANCE.start(this, true);
            }
        }
        
        // Start Foreground Service to keep it alive
        io.captain.tools.core.video.SleepModeService.Companion.start(this);
        
        // Pass current player to service for background session
        if (currentPlayer != null) {
            Intent intent = new Intent(this, io.captain.tools.core.video.SleepModeService.class);
            bindService(intent, new android.content.ServiceConnection() {
                @Override
                public void onServiceConnected(android.content.ComponentName name, android.os.IBinder service) {
                    if (service instanceof io.captain.tools.core.video.SleepModeService.LocalBinder) {
                        ((io.captain.tools.core.video.SleepModeService.LocalBinder) service).getService().setPlayer(currentPlayer);
                    }
                }
                @Override public void onServiceDisconnected(android.content.ComponentName name) {}
            }, Context.BIND_AUTO_CREATE);
        }
        
        Toast.makeText(this, R.string.sleep_mode_activated, Toast.LENGTH_SHORT).show();
    }

    private void activateSleepModeAfterEnd(Player.Listener listener) {
        if (currentPlayer != null) {
            currentPlayer.removeListener(listener);
            currentPlayer.setRepeatMode(Player.REPEAT_MODE_ONE);
            currentPlayer.play();
        }
        io.captain.tools.core.video.SleepModeManager.INSTANCE.start(this, true);
    }

    private void shareCurrentVideo() {
        if (currentIndex < 0 || currentIndex >=
videoPaths.size()) return;
        String path = videoPaths.get(currentIndex);
        File file = new File(path);
        
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("video/*");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, getString(R.string.share)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.failed_prepare_sharing, Toast.LENGTH_SHORT).show();
        }
    }

    private void showSpeedDialog() {
        if (currentPlayer == null) return;
        
        final float[] speeds = {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        String[] items = new String[speeds.length];
        for (int i = 0; i < speeds.length; i++) {
            items[i] = speeds[i] + "x";
        }

        int currentSelection = 0;
        
        float currentSpeed = currentPlayer.getPlaybackParameters().speed;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(currentSpeed - speeds[i]) < 0.01) {
                currentSelection = i;
                break;
            }
        }

        new androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle(R.string.playback_speed)
                .setSingleChoiceItems(items, currentSelection, (dialog, which) -> {
                    if (currentPlayer != null) {
                        currentPlayer.setPlaybackSpeed(speeds[which]);
                    }
                    dialog.dismiss();
                })
                .show();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void toggleReelsMode() {
        isReelsMode = !isReelsMode;
        updatePlayerSettings();
        
        if (viewPager != null) {
            viewPager.setUserInputEnabled(isReelsMode);
        }
        
        if (currentPlayerView != null) {
            if (isReelsMode) {
                currentPlayerView.hideController();
                currentPlayerView.setControllerAutoShow(false);
            } else {
                currentPlayerView.showController();
                currentPlayerView.setControllerAutoShow(true);
            }
        }
        
        String msg = isReelsMode ? getString(R.string.reels_mode_on) : getString(R.string.reels_mode_off);
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void startSpeedUp(float x) {
        if (currentPlayer == null || isSpeedingUp || isLocked) return;
        isSpeedingUp = true;
        wasSpeedingBeforeUp = true;
        originalSpeed = currentPlayer.getPlaybackParameters().speed;
        currentPlayer.setPlaybackSpeed(2.0f);

        if (currentPlayerView != null) currentPlayerView.hideController();

        float screenWidth = getResources().getDisplayMetrics().widthPixels;
        boolean isRtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        
        if (x < screenWidth / 2) {
            View visualLeftView = isRtl ? layoutSpeedRight : layoutSpeedLeft;
            if (visualLeftView != null) {
                visualLeftView.setVisibility(View.VISIBLE);
                visualLeftView.setAlpha(1.0f);
            }
        } else {
            View visualRightView = isRtl ? layoutSpeedLeft : layoutSpeedRight;
            if (visualRightView != null) {
                visualRightView.setVisibility(View.VISIBLE);
                visualRightView.setAlpha(1.0f);
            }
        }

        hideHandler.removeCallbacks(hideSpeedIndicatorsRunner);
        hideHandler.postDelayed(hideSpeedIndicatorsRunner, 2000);
    }

    private void stopSpeedUp() {
        if (!isSpeedingUp) return;
        isSpeedingUp = false;
        if (currentPlayer != null) {
            currentPlayer.setPlaybackSpeed(originalSpeed);
        }
        hideHandler.removeCallbacks(hideSpeedIndicatorsRunner);
        hideSpeedIndicatorsRunner.run();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void toggleLock(boolean lock) {
        isLocked = lock;
        if (isLocked) {
            if (currentPlayerView != null) currentPlayerView.hideController();
            if (viewLockTouch != null) viewLockTouch.setVisibility(View.VISIBLE);
            
            if (btnUnlock != null) {
                btnUnlock.setVisibility(View.VISIBLE);
                hideHandler.removeCallbacks(hideUnlockRunner);
                hideHandler.postDelayed(hideUnlockRunner, 3000);
            }
        } else {
            if (viewLockTouch != null) viewLockTouch.setVisibility(View.GONE);
            if (btnUnlock != null) btnUnlock.setVisibility(View.GONE);
            if (currentPlayerView != null) currentPlayerView.showController();
            hideHandler.removeCallbacks(hideUnlockRunner);
        }
    }

    private void setupGestures() {
        scaleGestureDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                return false; 
            }
        });

        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (isLocked || wasSpeedingBeforeUp) {
                    wasSpeedingBeforeUp = false;
                    return false;
                }
                
                if (currentPlayerView != null) {
                    if (isControllerVisible(currentPlayerView)) {
                        currentPlayerView.hideController();
                    } else {
                        currentPlayerView.showController();
                    }
                    return true;
                }
                return false;
            }

            @Override
            @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
            public boolean onDoubleTap(MotionEvent e) {
                if (isLocked) return false;

                if (isReelsMode) {
                    showHeartAnimation(e.getX(), e.getY());
                    recordInteraction(ReelsRecommendationManager.InteractionType.LIKE);
                } else {
                    float screenWidth = getResources().getDisplayMetrics().widthPixels;
                    if (currentPlayer != null) {
                        if (e.getX() < screenWidth / 2f) {
                            currentPlayer.seekTo(Math.max(0, currentPlayer.getCurrentPosition() - 10000));
                            showGestureOverlay(R.drawable.ic_rewind_10, "-10s", "svga/fast_forward.svga");
                        } else {
                            currentPlayer.seekTo(Math.min(currentPlayer.getDuration(), currentPlayer.getCurrentPosition() + 10000));
                            showGestureOverlay(R.drawable.ic_forward_15, "+10s", "svga/fast_forward.svga");
                        }
                    }
                }
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
                if (isLocked || isReelsMode) return false;
                
                float screenWidth = getResources().getDisplayMetrics().widthPixels;
                float screenHeight = getResources().getDisplayMetrics().heightPixels;
                float deltaY = distanceY / screenHeight;

                if (e1.getX() < screenWidth / 2f) {
                    adjustBrightness(deltaY);
                } else {
                    adjustVolume(deltaY);
                }
                return true;
            }
        });

        if (viewPager.getChildAt(0) != null) {
            viewPager.getChildAt(0).setOnTouchListener(null);
        }
    }

    private void showGestureOverlay(int iconRes, String value) {
        showGestureOverlay(iconRes, value, null);
    }

    private void showGestureOverlay(int iconRes, String value, String svgaAsset) {
        if (layoutGestureOverlay == null) return;
        
        tvGestureValue.setText(value);
        layoutGestureOverlay.setVisibility(View.VISIBLE);
        layoutGestureOverlay.setAlpha(1.0f);

        if (svgaAsset != null && svgaGestureView != null) {
            io.captain.tools.util.SvgaHelper.playAssetAnimation(this, svgaGestureView, svgaAsset, imgGestureIcon);
        } else {
            if (svgaGestureView != null) svgaGestureView.setVisibility(View.GONE);
            if (imgGestureIcon != null) {
                imgGestureIcon.setImageResource(iconRes);
                imgGestureIcon.setVisibility(View.VISIBLE);
            }
        }

        hideHandler.removeCallbacks(hideGestureOverlayRunner);
        hideHandler.postDelayed(hideGestureOverlayRunner, 1200);
    }

    private void adjustVolume(float delta) {
        if (audioManager == null) return;
        int maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
        
        float factor = delta * maxVolume * 2.0f;
        int step = (int) factor;
        if (step == 0 && Math.abs(delta) > 0.001) step = delta > 0 ? 1 : -1;
        
        int nextVolume = Math.max(0, Math.min(maxVolume, currentVolume + step));
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVolume, 0);
        
        int percent = (int) ((nextVolume / (float) maxVolume) * 100);
        showGestureOverlay(R.drawable.ic_volume, percent + "%", "svga/volume.svga");
    }

    @androidx.media3.common.util.UnstableApi
    private boolean isControllerVisible(PlayerView playerView) {
        return playerView != null && playerView.isControllerFullyVisible();
    }

    private void showHeartAnimation(float x, float y) {
        ImageView imgHeart = findViewById(R.id.img_heart_animation);
        if (imgHeart == null) return;

        imgHeart.setX(x - imgHeart.getWidth() / 2f);
        imgHeart.setY(y - imgHeart.getHeight() / 2f);
        imgHeart.setVisibility(View.VISIBLE);
        imgHeart.setAlpha(0.8f);
        imgHeart.setScaleX(0.5f);
        imgHeart.setScaleY(0.5f);

        imgHeart.animate()
                .alpha(0f)
                .scaleX(1.2f)
                .scaleY(1.2f)
                .setDuration(500)
                .withEndAction(() -> imgHeart.setVisibility(View.GONE))
                .start();
    }

    private void recordInteraction(ReelsRecommendationManager.InteractionType type) {
        if (currentIndex < 0 || currentIndex >= videoPaths.size()) return;
        if (type == ReelsRecommendationManager.InteractionType.WATCH_100 && reported100) return;

        String path = videoPaths.get(currentIndex);
        new Thread(() -> {
            try {
                recommendationManager.recordInteraction(path, type);
            } catch (Exception e) {
                io.captain.tools.util.ZLog.e("VideoViewerActivity: Failed to record interaction", e);
            }
        }).start();
    }

    private final Runnable hideUnlockRunner = () -> {
        if (isLocked && btnUnlock != null) btnUnlock.setVisibility(View.GONE);
    };

    private void adjustBrightness(float delta) {
        Window window = getWindow();
        WindowManager.LayoutParams lp = window.getAttributes();
        float currentBrightness = lp.screenBrightness;
        if (currentBrightness < 0) currentBrightness = 0.5f;
        currentBrightness += (delta * 0.5f);
        currentBrightness = Math.max(0.01f, Math.min(1.0f, currentBrightness));
        lp.screenBrightness = currentBrightness;
        window.setAttributes(lp);
        
        int percent = (int) (currentBrightness * 100);
        showGestureOverlay(R.drawable.ic_brightness, percent + "%", "svga/brightness.svga");
    }

    private void toggleOrientation() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
    }

    private void hideSystemUI() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller = new WindowInsetsControllerCompat(getWindow(), getWindow().getDecorView());
        controller.hide(WindowInsetsCompat.Type.systemBars());
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUI();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (currentPlayer != null && !io.captain.tools.core.video.SleepModeManager.INSTANCE.isRunning()) {
            currentPlayer.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (adapter != null) adapter.releaseAll();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public void enterPipMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder();
                Rational aspectRatio = new Rational(16, 9);
                if (currentPlayer != null && currentPlayer.getVideoFormat() != null) {
                    int w = currentPlayer.getVideoFormat().width;
                    int h = currentPlayer.getVideoFormat().height;
                    if (w > 0 && h > 0) {
                        aspectRatio = new Rational(w, h);
                    }
                }
                builder.setAspectRatio(aspectRatio);
                enterPictureInPictureMode(builder.build());
            } catch (Exception e) {
                Toast.makeText(this, "PIP error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "PIP requires Android 8.0+", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, @NonNull Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (isInPictureInPictureMode) {
            if (currentPlayerView != null) {
                currentPlayerView.hideController();
            }
        } else {
            if (currentPlayerView != null && !isReelsMode) {
                currentPlayerView.showController();
            }
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (currentPlayer != null && currentPlayer.isPlaying()) {
            enterPipMode();
        }
    }
}
