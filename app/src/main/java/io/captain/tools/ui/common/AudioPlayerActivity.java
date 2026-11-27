package io.captain.tools.ui.common;

import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.OptIn;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.util.Locale;

import io.captain.tools.R;
import io.captain.tools.util.ZLog;

/**
 * AudioPlayerActivity - Professional Media3 (ExoPlayer) implementation.
 * Supports Opus, AAC, MP3 and high-fidelity system recordings.
 */
public class AudioPlayerActivity extends AppCompatActivity {

    private ExoPlayer player;
    private SeekBar seekBar;
    private TextView tvCurrentTime, tvTotalTime, tvAudioName;
    private MaterialButton btnPlayPause;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable updateSeekBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_audio_player);

        initViews();
        String audioPath = getIntent().getStringExtra("audio_path");

        if (audioPath != null && !audioPath.isEmpty()) {
            File file = new File(audioPath);
            if (file.exists()) {
                tvAudioName.setText(file.getName());
                setupExoPlayer(file);
            } else {
                Toast.makeText(this, R.string.file_not_found, Toast.LENGTH_SHORT).show();
                finish();
            }
        } else {
            Toast.makeText(this, R.string.err_invalid_path, Toast.LENGTH_SHORT).show();
            finish();
        }

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish();
            }
        });
    }

    private void initViews() {
        tvAudioName = findViewById(R.id.tvAudioName);
        tvCurrentTime = findViewById(R.id.tvCurrentTime);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        seekBar = findViewById(R.id.seekBar);
        btnPlayPause = findViewById(R.id.btnPlayPause);

        btnPlayPause.setOnClickListener(v -> togglePlayPause());

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && player != null) {
                    player.seekTo(progress);
                    tvCurrentTime.setText(formatTime(progress));
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                handler.removeCallbacks(updateSeekBar);
            }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                if (player != null && player.isPlaying()) {
                    updateSeekBarProgress();
                }
            }
        });
    }

    @OptIn(markerClass = UnstableApi.class)
    private void setupExoPlayer(File file) {
        try {
            player = new ExoPlayer.Builder(this).build();
            Uri uri = Uri.fromFile(file);
            MediaItem mediaItem = MediaItem.fromUri(uri);
            
            player.setMediaItem(mediaItem);
            player.prepare();
            player.setPlayWhenReady(true);

            player.addListener(new Player.Listener() {
                @Override
                public void onPlaybackStateChanged(int state) {
                    if (state == Player.STATE_READY) {
                        int duration = (int) player.getDuration();
                        seekBar.setMax(duration);
                        tvTotalTime.setText(formatTime(duration));
                        btnPlayPause.setIconResource(android.R.drawable.ic_media_pause);
                        updateSeekBarProgress();
                    } else if (state == Player.STATE_ENDED) {
                        btnPlayPause.setIconResource(android.R.drawable.ic_media_play);
                        handler.removeCallbacks(updateSeekBar);
                        seekBar.setProgress(0);
                        tvCurrentTime.setText("00:00");
                    }
                }

                @Override
                public void onPlayerError(PlaybackException error) {
                    ZLog.e("AudioPlayer: ExoPlayer error: " + error.getMessage());
                    Toast.makeText(AudioPlayerActivity.this, R.string.err_play_audio, Toast.LENGTH_SHORT).show();
                    finish();
                }

                @Override
                public void onIsPlayingChanged(boolean isPlaying) {
                    if (isPlaying) {
                        btnPlayPause.setIconResource(android.R.drawable.ic_media_pause);
                        updateSeekBarProgress();
                    } else {
                        btnPlayPause.setIconResource(android.R.drawable.ic_media_play);
                        handler.removeCallbacks(updateSeekBar);
                    }
                }
            });

        } catch (Exception e) {
            ZLog.e("AudioPlayer: Failed to init ExoPlayer", e);
            Toast.makeText(this, R.string.err_init_player, Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void togglePlayPause() {
        if (player == null) return;
        if (player.isPlaying()) {
            player.pause();
        } else {
            if (player.getPlaybackState() == Player.STATE_ENDED) {
                player.seekTo(0);
            }
            player.play();
        }
    }

    private void updateSeekBarProgress() {
        handler.removeCallbacks(updateSeekBar);
        updateSeekBar = new Runnable() {
            @Override
            public void run() {
                if (player != null && player.isPlaying()) {
                    int currentPos = (int) player.getCurrentPosition();
                    seekBar.setProgress(currentPos);
                    tvCurrentTime.setText(formatTime(currentPos));
                    handler.postDelayed(this, 1000);
                }
            }
        };
        handler.post(updateSeekBar);
    }

    private String formatTime(int ms) {
        int totalSeconds = ms / 1000;
        int seconds = totalSeconds % 60;
        int minutes = (totalSeconds / 60) % 60;
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds);
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) {
            player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(updateSeekBar);
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
