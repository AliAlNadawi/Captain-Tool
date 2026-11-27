package io.captain.tools.ui.dialog

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.captain.tools.R
import io.captain.tools.databinding.DialogAddPageBinding

/**
 * DialogAddPage — Custom BottomSheet matching iLovePDF Add Page Dialog.
 */
class DialogAddPage(
    private val context: Context,
    private val onAddPage: (backgroundColor: Int, patternResId: Int?, pageSize: String, isLandscape: Boolean) -> Unit
) {

    private var selectedColor = Color.WHITE
    private var selectedPatternResId: Int? = null

    fun show() {
        val binding = DialogAddPageBinding.inflate(LayoutInflater.from(context))
        val dialog = BottomSheetDialog(context, R.style.Theme_Z_BottomSheet)
        dialog.setContentView(binding.root)

        // Setup Page Size Spinner
        val sizes = arrayOf("استخدام حجم المستند", "A4", "Letter", "A3")
        binding.spinnerPageSize.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, sizes)

        // Setup Orientation Spinner
        val orientations = arrayOf("رأسي (Portrait)", "أفقي (Landscape)")
        binding.spinnerOrientation.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, orientations)

        val checkmarks = listOf(
            binding.ivCheckDots,
            binding.ivCheckNone,
            binding.ivCheckBlue,
            binding.ivCheckYellow,
            binding.ivCheckCream,
            binding.ivCheckWarmWhite,
            binding.ivCheckWhite
        )

        fun selectCheckmark(selectedCheck: View) {
            checkmarks.forEach { it.visibility = View.GONE }
            selectedCheck.visibility = View.VISIBLE
        }

        // Click Listeners
        binding.btnPatternDots.setOnClickListener {
            selectedColor = Color.WHITE
            selectedPatternResId = R.drawable.bg_page_pattern_5mm_dot
            selectCheckmark(binding.ivCheckDots)
        }

        binding.btnPatternNone.setOnClickListener {
            selectedColor = Color.TRANSPARENT
            selectedPatternResId = null
            selectCheckmark(binding.ivCheckNone)
        }

        binding.containerColorBlue.setOnClickListener {
            selectedColor = Color.parseColor("#3B82F6")
            selectedPatternResId = null
            selectCheckmark(binding.ivCheckBlue)
        }

        binding.containerColorYellow.setOnClickListener {
            selectedColor = Color.parseColor("#FDE047")
            selectedPatternResId = null
            selectCheckmark(binding.ivCheckYellow)
        }

        binding.containerColorCream.setOnClickListener {
            selectedColor = Color.parseColor("#FEF3C7")
            selectedPatternResId = null
            selectCheckmark(binding.ivCheckCream)
        }

        binding.containerColorWarmWhite.setOnClickListener {
            selectedColor = Color.parseColor("#FDFBF0")
            selectedPatternResId = null
            selectCheckmark(binding.ivCheckWarmWhite)
        }

        binding.containerColorWhite.setOnClickListener {
            selectedColor = Color.WHITE
            selectedPatternResId = null
            selectCheckmark(binding.ivCheckWhite)
        }

        binding.btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        binding.btnAddPage.setOnClickListener {
            val size = binding.spinnerPageSize.selectedItem.toString()
            val isLandscape = binding.spinnerOrientation.selectedItemPosition == 1
            onAddPage(selectedColor, selectedPatternResId, size, isLandscape)
            dialog.dismiss()
        }

        dialog.show()
    }
}
