package io.captain.tools.ui.dialog

import android.app.AlertDialog
import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import io.captain.tools.R
import io.captain.tools.model.FileModel
import io.captain.tools.util.formatSize

object PropertiesDialog {
    fun show(context: Context, model: FileModel) {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_properties, null)
        val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(view).create()

        val tvName = view.findViewById<TextView>(R.id.tvName)
        val tvPath = view.findViewById<TextView>(R.id.tvPath)
        val tvSize = view.findViewById<TextView>(R.id.tvSize)
        val tvType = view.findViewById<TextView>(R.id.tvType)
        val btnOk = view.findViewById<Button>(R.id.btnOk)
        val btnOpenWith = view.findViewById<Button>(R.id.btnOpenWith)

        tvName.text = model.name
        tvPath.text = model.path
        tvSize.text = if (model.isDirectory) "--" else model.size.formatSize()
        tvType.text = if (model.isDirectory) context.getString(R.string.folder_label) else getFileType(model.name)

        if (model.isDirectory) {
            btnOpenWith.visibility = View.GONE
        } else {
            btnOpenWith.setOnClickListener {
                dialog.dismiss()
                io.captain.tools.util.FileRouter.openWith(context, model)
            }
        }

        // Setup Long Press to Copy
        setupCopy(context, tvName, context.getString(R.string.name), model.name)
        setupCopy(context, tvPath, context.getString(R.string.path), model.path)
        setupCopy(context, tvSize, context.getString(R.string.size), tvSize.text.toString())
        setupCopy(context, tvType, context.getString(R.string.type), tvType.text.toString())

        btnOk.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun setupCopy(context: Context, view: View, label: String, text: String) {
        view.setOnLongClickListener {
            try {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText(label, text)
                clipboard.setPrimaryClip(clip)
                
                // Show a modern-style toast if possible, or standard toast
                val msg = context.getString(R.string.msg_copied, text)
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                // Silently fail or log
            }
            true
        }
    }

    private fun getFileType(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return if (ext.isEmpty()) "File" else ext.uppercase()
    }
}
