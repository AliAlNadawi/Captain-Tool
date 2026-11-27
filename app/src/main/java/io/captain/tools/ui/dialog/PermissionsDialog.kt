package io.captain.tools.ui.dialog

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Window
import io.captain.tools.R
import io.captain.tools.core.system.TaskScheduler
import io.captain.tools.databinding.DialogPermissionsBinding
import io.captain.tools.model.FileModel
import java.io.File

class PermissionsDialog(
    context: Context,
    private val file: FileModel,
    private val onSaved: () -> Unit
) : Dialog(context) {

    private lateinit var binding: DialogPermissionsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        binding = DialogPermissionsBinding.inflate(LayoutInflater.from(context))
        setContentView(binding.root)
        window?.setBackgroundDrawableResource(R.drawable.bg_dialog_modern)
        window?.setClipToOutline(true)

        binding.tvFileName.text = file.name

        loadCurrentPermissions()

        binding.cbOwnerRead.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbOwnerWrite.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbOwnerExec.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbGroupRead.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbGroupWrite.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbGroupExec.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbOtherRead.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbOtherWrite.setOnCheckedChangeListener { _, _ -> updateOctalText() }
        binding.cbOtherExec.setOnCheckedChangeListener { _, _ -> updateOctalText() }

        binding.btnCancel.setOnClickListener { dismiss() }
        binding.btnSave.setOnClickListener { savePermissions() }
    }

    private fun loadCurrentPermissions() {
        setCheckboxesFromOctal("644")
    }

    private fun setCheckboxesFromOctal(octal: String) {
        if (octal.length != 3) return
        val owner = octal[0].toString().toInt(8)
        val group = octal[1].toString().toInt(8)
        val other = octal[2].toString().toInt(8)

        binding.cbOwnerRead.isChecked = (owner and 4) != 0
        binding.cbOwnerWrite.isChecked = (owner and 2) != 0
        binding.cbOwnerExec.isChecked = (owner and 1) != 0

        binding.cbGroupRead.isChecked = (group and 4) != 0
        binding.cbGroupWrite.isChecked = (group and 2) != 0
        binding.cbGroupExec.isChecked = (group and 1) != 0

        binding.cbOtherRead.isChecked = (other and 4) != 0
        binding.cbOtherWrite.isChecked = (other and 2) != 0
        binding.cbOtherExec.isChecked = (other and 1) != 0

        updateOctalText()
    }

    private fun calculateOctal(): String {
        var owner = 0
        if (binding.cbOwnerRead.isChecked) owner += 4
        if (binding.cbOwnerWrite.isChecked) owner += 2
        if (binding.cbOwnerExec.isChecked) owner += 1

        var group = 0
        if (binding.cbGroupRead.isChecked) group += 4
        if (binding.cbGroupWrite.isChecked) group += 2
        if (binding.cbGroupExec.isChecked) group += 1

        var other = 0
        if (binding.cbOtherRead.isChecked) other += 4
        if (binding.cbOtherWrite.isChecked) other += 2
        if (binding.cbOtherExec.isChecked) other += 1

        return "$owner$group$other"
    }

    private fun updateOctalText() {
        binding.tvOctal.text = calculateOctal()
    }

    private fun savePermissions() {
        val realFile = file.realFile ?: File(file.path)
        TaskScheduler.submit(object : TaskScheduler.Task("Chmod", TaskScheduler.Priority.HIGH) {
            override fun onExecute() {
                try {
                    if (realFile.exists()) {
                        realFile.setReadable(binding.cbOwnerRead.isChecked)
                        realFile.setWritable(binding.cbOwnerWrite.isChecked)
                        realFile.setExecutable(binding.cbOwnerExec.isChecked)
                    }
                    TaskScheduler.runOnMain {
                        onSaved()
                        dismiss()
                    }
                } catch (e: Exception) {
                    TaskScheduler.runOnMain { dismiss() }
                }
            }
        })
    }
}
