package io.captain.tools.ui.dialog

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.view.LayoutInflater
import android.view.View
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.slider.Slider
import io.captain.tools.R
import io.captain.tools.databinding.DialogEqualizerBinding
import io.captain.tools.util.ZLog

/**
 * EqualizerDialog — High Performance 5-Band Audio Equalizer & Spatializer.
 * Connects directly to ExoPlayer / MediaPlayer audioSessionId.
 */
class EqualizerDialog(
    private val context: Context,
    private val audioSessionId: Int
) {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    companion object {
        private const val TAG = "EqualizerDialog"
        private const val PREFS_NAME = "captain_equalizer_prefs"
    }

    fun show() {
        if (audioSessionId == 0) {
            ZLog.w("$TAG: Invalid audioSessionId (0) — Equalizer unavailable")
            return
        }

        try {
            equalizer = Equalizer(0, audioSessionId).apply { enabled = true }
            bassBoost = BassBoost(0, audioSessionId).apply { enabled = true }
            virtualizer = Virtualizer(0, audioSessionId).apply { enabled = true }
        } catch (e: Exception) {
            ZLog.e("$TAG: Failed to initialize AudioFX: ${e.message}", e)
        }

        val binding = DialogEqualizerBinding.inflate(LayoutInflater.from(context))
        val dialog = BottomSheetDialog(context, R.style.Theme_Z_BottomSheet)
        dialog.setContentView(binding.root)

        setupUI(binding)
        dialog.show()

        dialog.setOnDismissListener {
            savePreferences(binding)
        }
    }

    private fun setupUI(b: DialogEqualizerBinding) {
        val eq = equalizer ?: return

        // 1. Toggle Equalizer On/Off
        b.switchEqualizer.setOnCheckedChangeListener { _, isChecked ->
            b.containerEqualizerContent.visibility = if (isChecked) View.VISIBLE else View.GONE
            try {
                eq.enabled = isChecked
                bassBoost?.enabled = isChecked
                virtualizer?.enabled = isChecked
            } catch (_: Exception) {}
        }

        // 2. Setup Sliders for 5 Bands
        val sliders = listOf(b.sliderBand0, b.sliderBand1, b.sliderBand2, b.sliderBand3, b.sliderBand4)
        val bandRange = eq.bandLevelRange ?: shortArrayOf(-1500, 1500)
        val minLevel = bandRange[0] / 100f
        val maxLevel = bandRange[1] / 100f

        val numBands = eq.numberOfBands.toInt().coerceAtMost(5)
        for (i in 0 until 5) {
            val slider = sliders[i]
            if (i < numBands) {
                val currentLevel = eq.getBandLevel(i.toShort()) / 100f
                slider.valueFrom = minLevel
                slider.valueTo = maxLevel
                slider.value = currentLevel.coerceIn(minLevel, maxLevel)

                slider.addOnChangeListener { _, value, fromUser ->
                    if (fromUser) {
                        try {
                            eq.setBandLevel(i.toShort(), (value * 100).toInt().toShort())
                        } catch (_: Exception) {}
                    }
                }
            } else {
                slider.visibility = View.GONE
            }
        }

        // 3. Preset Selection
        b.chipGroupPresets.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            val presetIndex = when (checkedIds[0]) {
                R.id.chipPresetFlat -> 0
                R.id.chipPresetPop -> 1
                R.id.chipPresetRock -> 2
                R.id.chipPresetJazz -> 3
                R.id.chipPresetClassical -> 4
                R.id.chipPresetHeavyMetal -> 5
                else -> 0
            }

            try {
                if (presetIndex < eq.numberOfPresets) {
                    eq.usePreset(presetIndex.toShort())
                    // Update Sliders to reflect new Preset values
                    for (i in 0 until numBands) {
                        val level = eq.getBandLevel(i.toShort()) / 100f
                        sliders[i].value = level.coerceIn(minLevel, maxLevel)
                    }
                }
            } catch (_: Exception) {}
        }

        // 4. Bass Boost Slider
        bassBoost?.let { bb ->
            b.sliderBassBoost.value = (bb.roundedStrength / 10f).coerceIn(0f, 1000f)
            b.sliderBassBoost.addOnChangeListener { _, value, fromUser ->
                if (fromUser) {
                    try {
                        bb.setStrength(value.toInt().toShort())
                    } catch (_: Exception) {}
                }
            }
        }

        // 5. Virtualizer Slider
        virtualizer?.let { virt ->
            b.sliderVirtualizer.value = (virt.roundedStrength / 10f).coerceIn(0f, 1000f)
            b.sliderVirtualizer.addOnChangeListener { _, value, fromUser ->
                if (fromUser) {
                    try {
                        virt.setStrength(value.toInt().toShort())
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun savePreferences(b: DialogEqualizerBinding) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean("eq_enabled", b.switchEqualizer.isChecked)
            putFloat("bass_boost", b.sliderBassBoost.value)
            putFloat("virtualizer", b.sliderVirtualizer.value)
            apply()
        }
    }
}
