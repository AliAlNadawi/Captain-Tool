@file:JvmName("DialogHelper")

package io.captain.tools.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.annotation.*
import androidx.appcompat.app.AlertDialog
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.captain.tools.R
import io.captain.tools.model.FileModel
import java.util.*

// --- LOADING ---
@JvmOverloads
fun showLoadingDialog(context: Context, msg: String = ""): AlertDialog {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_loading, null)
    v.findViewById<TextView>(R.id.loadingText)?.text = msg
    val dialog = AlertDialog.Builder(context).setView(v).setCancelable(false).create()
    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.85).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    return dialog
}
fun showLoadingDialog(context: Context, @StringRes titleRes: Int): AlertDialog = showLoadingDialog(context, context.getString(titleRes))
fun Context.showLoadingDialogInternal(msg: String) = showLoadingDialog(this, msg)
fun Context.showLoadingDialogInternal(@StringRes titleRes: Int) = showLoadingDialog(this, titleRes)
fun AlertDialog.updateLoading(message: String, progress: Int) {
    findViewById<TextView>(R.id.loadingText)?.text = message
    val pb = findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.loadingProgress)
    if (pb != null) {
        if (progress in 0..100) { pb.isIndeterminate = false; pb.setProgress(progress, true) }
        else pb.isIndeterminate = true
    }
}
@JvmName("updateLoadingDialog")
fun updateLoadingDialog(dialog: AlertDialog?, message: String, progress: Int) = dialog?.updateLoading(message, progress)

// --- DUAL PROGRESS (COPY / MOVE / TRANSFER) ---
data class DualProgressController(
    val dialog: AlertDialog,
    val updateProgress: (io.captain.tools.core.system.FileTransferEngine.ProgressInfo) -> Unit,
    val dismiss: () -> Unit
)

fun showDualProgressDialog(
    context: Context,
    title: String,
    onCancelRequested: () -> Unit
): DualProgressController {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_dual_progress, null)
    val tvTitle = v.findViewById<TextView>(R.id.tvTitle)
    val tvCurrentFile = v.findViewById<TextView>(R.id.tvCurrentFile)
    val progressCurrent = v.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressCurrent)
    val tvTotal = v.findViewById<TextView>(R.id.tvTotal)
    val progressTotal = v.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.progressTotal)
    val tvSpeed = v.findViewById<TextView>(R.id.tvSpeed)
    val tvEta = v.findViewById<TextView>(R.id.tvEta)
    val btnCancel = v.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCancelTransfer)

    tvTitle?.text = title

    val dialog = AlertDialog.Builder(context)
        .setView(v)
        .setCancelable(false)
        .create()

    btnCancel?.setOnClickListener {
        btnCancel.isEnabled = false
        btnCancel.text = context.getString(R.string.processing)
        onCancelRequested()
    }

    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.88).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    val updateFn: (io.captain.tools.core.system.FileTransferEngine.ProgressInfo) -> Unit = { info ->
        tvCurrentFile?.text = info.currentFileName
        progressCurrent?.setProgress(info.currentFilePercent, true)
        tvTotal?.text = "${info.bytesTransferred.formatSize()} / ${info.totalBytes.formatSize()} (${info.totalPercent}%)"
        progressTotal?.setProgress(info.totalPercent, true)
        tvSpeed?.text = info.formattedSpeed
        tvEta?.text = "ETA: ${info.formattedEta}"
    }

    return DualProgressController(
        dialog = dialog,
        updateProgress = updateFn,
        dismiss = {
            if (dialog.isShowing) {
                try { dialog.dismiss() } catch (_: Exception) {}
            }
        }
    )
}

// --- PRIVACY / ABOUT ---
fun showPrivacyPolicyDialog(context: Context, onAccepted: () -> Unit, onExit: () -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_privacy_policy, null)
    val dialog = AlertDialog.Builder(context).setView(v).setCancelable(false).create()
    val tvMessage = v.findViewById<TextView>(R.id.tvPolicyMessage)
    val baseText = context.getString(R.string.privacy_policy_msg)
    val spannable = android.text.SpannableString(baseText)
    fun makeLink(targetRes: Int, url: String) {
        val target = context.getString(targetRes)
        val start = baseText.indexOf(target)
        if (start != -1) {
            spannable.setSpan(object : android.text.style.ClickableSpan() {
                override fun onClick(widget: View) {
                    try { CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) }
                    catch (e: Exception) { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                }
                override fun updateDrawState(ds: android.text.TextPaint) {
                    super.updateDrawState(ds)
                    ds.color = ContextCompat.getColor(context, R.color.colorPrimary); ds.isUnderlineText = true; ds.isFakeBoldText = true
                }
            }, start, start + target.length, android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    makeLink(R.string.privacy_policy_label, "https://captain-tools.github.io/privacy-policy/")
    makeLink(R.string.terms_of_service_label, "https://captain-tools.github.io/privacy-policy/terms.html")
    tvMessage.text = spannable
    tvMessage.movementMethod = android.text.method.LinkMovementMethod.getInstance()
    v.findViewById<View>(R.id.btnAccept)?.setOnClickListener { dialog.dismiss(); onAccepted() }
    v.findViewById<View>(R.id.btnExit)?.setOnClickListener { dialog.dismiss(); onExit() }
    dialog.show()
    dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
}
@JvmName("showPrivacyPolicyDialogExt")
fun Context.showPrivacyPolicyDialog(onAccepted: () -> Unit, onExit: () -> Unit) = showPrivacyPolicyDialog(this, onAccepted, onExit)

fun showAboutDialog(context: Context) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_about, null)
    val dialog = AlertDialog.Builder(context).setView(v).create()
    val tvVersion = v.findViewById<TextView>(R.id.tvVersion)
    try {
        val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        tvVersion.text = "${context.getString(R.string.app_version)} ${pInfo.versionName}"
    } catch (e: Exception) { tvVersion?.visibility = View.GONE }
    v.findViewById<View>(R.id.btnEmailSupport)?.setOnClickListener {
        val intent = Intent(Intent.ACTION_SENDTO).apply { data = Uri.parse("mailto:captaintoolssupport@gmail.com") }
        try { 
            context.startActivity(intent) 
        } catch (e: Exception) {
            ZLog.e("Failed to start email client", e)
        }
    }
    dialog.show()
    dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
}

@JvmName("showAboutDialogExt")
fun Context.showAboutDialog() = showAboutDialog(this)

// --- THE MASTER ALERT ---
private fun baseShowModernAlert(
    context: Context,
    title: String? = null,
    titleRes: Int = 0,
    message: String? = null,
    messageRes: Int = 0,
    posRes: Int = R.string.ok,
    negRes: Int = 0,
    neuRes: Int = 0,
    isCritical: Boolean = false,
    onPos: (() -> Unit)? = null,
    onNeg: (() -> Unit)? = null,
    onNeu: (() -> Unit)? = null
) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_modern_alert, null)
    val dialog = AlertDialog.Builder(context).setView(v).create()
    
    val tvTitle = v.findViewById<TextView>(R.id.tvAlertTitle)
    if (title != null) tvTitle.text = title else if (titleRes != 0) tvTitle.setText(titleRes)
    if (isCritical) tvTitle.setTextColor(Color.RED)
    
    val tvMessage = v.findViewById<TextView>(R.id.tvAlertMessage)
    if (message != null) tvMessage.text = message else if (messageRes != 0) tvMessage.setText(messageRes)
    
    v.findViewById<MaterialButton>(R.id.btnPositive)?.apply {
        setText(posRes)
        setOnClickListener { dialog.dismiss(); onPos?.invoke() }
    }
    
    val btnNeg = v.findViewById<MaterialButton>(R.id.btnNegative)
    if (negRes != 0) {
        btnNeg?.visibility = View.VISIBLE
        btnNeg?.setText(negRes)
        btnNeg?.setOnClickListener { dialog.dismiss(); onNeg?.invoke() }
    } else {
        btnNeg?.setOnClickListener { dialog.dismiss() }
    }
    
    val btnNeu = v.findViewById<MaterialButton>(R.id.btnNeutral)
    if (btnNeu != null) {
        if (neuRes != 0) {
            btnNeu.visibility = View.VISIBLE
            btnNeu.setText(neuRes)
            btnNeu.setOnClickListener { dialog.dismiss(); onNeu?.invoke() }
        } else btnNeu.visibility = View.GONE
    }
    dialog.show()
    dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.88).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
}

// Overloads for all known calls
fun Context.showModernAlertInternal(@StringRes titleRes: Int, message: String, @StringRes posRes: Int) = 
    baseShowModernAlert(this, titleRes = titleRes, message = message, posRes = posRes)

fun Context.showModernAlertInternal(@StringRes titleRes: Int, message: String, @StringRes posRes: Int, isCritical: Boolean, onPos: () -> Unit) = 
    baseShowModernAlert(this, titleRes = titleRes, message = message, posRes = posRes, isCritical = isCritical, onPos = onPos)

fun Context.showModernAlertInternal(@StringRes titleRes: Int, msg: String, @StringRes posRes: Int, @StringRes negRes: Int, @StringRes neuRes: Int, onPos: () -> Unit, onNeu: () -> Unit) = 
    baseShowModernAlert(this, titleRes = titleRes, message = msg, posRes = posRes, negRes = negRes, neuRes = neuRes, onPos = onPos, onNeu = onNeu)

fun Context.showModernAlertInternal(@StringRes titleRes: Int, message: String, @StringRes posRes: Int, @StringRes negRes: Int, onPos: (() -> Unit)? = null, onNeg: (() -> Unit)? = null) = 
    baseShowModernAlert(this, titleRes = titleRes, message = message, posRes = posRes, negRes = negRes, onPos = onPos, onNeg = onNeg)

fun Context.showModernAlertInternal(@StringRes titleRes: Int, message: Any, @StringRes posRes: Int = R.string.ok, @StringRes negRes: Int = 0, isCritical: Boolean = false, onPos: (() -> Unit)? = null, onNeg: (() -> Unit)? = null) {
    if (message is Int) baseShowModernAlert(this, titleRes = titleRes, messageRes = message, posRes = posRes, negRes = negRes, isCritical = isCritical, onPos = onPos, onNeg = onNeg)
    else baseShowModernAlert(this, titleRes = titleRes, message = message.toString(), posRes = posRes, negRes = negRes, isCritical = isCritical, onPos = onPos, onNeg = onNeg)
}

fun Context.showModernAlertInternal(title: String, message: String, @StringRes posRes: Int, isCritical: Boolean, onPos: () -> Unit) = 
    baseShowModernAlert(this, title = title, message = message, posRes = posRes, isCritical = isCritical, onPos = onPos)

@JvmName("showModernAlert")
fun showModernAlert(context: Context, @StringRes titleRes: Int, @StringRes msgRes: Int, @StringRes posRes: Int, onPos: Runnable?) = 
    baseShowModernAlert(context, titleRes = titleRes, messageRes = msgRes, posRes = posRes, onPos = { onPos?.run() })

// --- MENUS ---
fun showCustomMenuInternal(context: Context, parent: ViewGroup?): BottomSheetDialog {
    val dialog = BottomSheetDialog(context, R.style.Theme_Z_BottomSheet)
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_custom_menu, parent, false)
    dialog.setContentView(v)
    return dialog
}
@JvmName("showCustomMenuInternalExt")
fun Context.showCustomMenuInternal(parent: ViewGroup?) = showCustomMenuInternal(this, parent)
fun ViewGroup.addMenuItemInternal(title: String, @DrawableRes iconRes: Int, @ColorInt tintColor: Int, onClick: (View) -> Unit) {
    val item = LayoutInflater.from(context).inflate(R.layout.item_context_menu, this, false)
    item.findViewById<TextView>(R.id.menuTitle).text = title
    item.findViewById<ImageView>(R.id.menuIcon)?.apply { setImageResource(iconRes); setColorFilter(tintColor) }
    item.setOnClickListener { onClick(it) }
    addView(item)
}
fun ViewGroup.addGridItemInternal(title: String, @DrawableRes iconRes: Int, @ColorInt tintColor: Int, onClick: (View) -> Unit) {
    val item = LayoutInflater.from(context).inflate(R.layout.item_grid_menu, this, false)
    item.findViewById<TextView>(R.id.menuTitle).text = title
    item.findViewById<ImageView>(R.id.menuIcon)?.apply { setImageResource(iconRes); setColorFilter(tintColor) }
    item.setOnClickListener { onClick(it) }
    addView(item)
}
fun ViewGroup.addDividerInternal() {
    LayoutInflater.from(context).inflate(R.layout.item_divider, this, true)
}

// --- EDIT TEXT ---
@JvmOverloads
fun showEditTextDialog(context: Context, @StringRes titleRes: Int, @StringRes hintRes: Int, initialText: String? = null, validation: ((String) -> String?)? = null, onTextEntered: (String) -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_edit_text_modern, null)
    val dialog = AlertDialog.Builder(context, R.style.CustomAlertDialog).setView(v).create()
    v.findViewById<TextView>(R.id.tvDialogTitle).setText(titleRes)
    val et = v.findViewById<TextInputEditText>(R.id.etDialogInput)
    et.setHint(hintRes)
    if (initialText != null) et.setText(initialText)
    val til = v.findViewById<TextInputLayout>(R.id.tilInput)
    et.addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) { til?.error = validation?.invoke(s.toString()) }
    })
    v.findViewById<View>(R.id.btnPositive)?.setOnClickListener {
        val text = et.text.toString().trim()
        if (validation?.invoke(text) == null && text.isNotEmpty()) { onTextEntered(text); dialog.dismiss() }
    }
    v.findViewById<View>(R.id.btnNegative)?.setOnClickListener { dialog.dismiss() }
    dialog.show()
    
    dialog.window?.let { window ->
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.9).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setBackgroundDrawableResource(android.R.color.transparent)
    }
}
fun showEditTextDialog(context: Context, @StringRes title: Int, @StringRes hint: Int, initial: String?, onEntered: OnTextEnteredListener) = 
    showEditTextDialog(context, title, hint, initial, null) { onEntered.onTextEntered(it) }
fun Context.showEditTextDialogInternal(@StringRes titleRes: Int, @StringRes hintRes: Int, initialText: String? = null, validation: ((String) -> String?)? = null, onTextEntered: (String) -> Unit) = 
    showEditTextDialog(this, titleRes, hintRes, initialText, validation, onTextEntered)

// --- FILE OPS ---
fun showConflictDialog(context: Context, incoming: FileModel, existing: FileModel, isCopy: Boolean, callback: (ConflictStrategy, Boolean) -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_file_conflict, null)
    val dialog = AlertDialog.Builder(context).setView(v).create()
    v.findViewById<TextView>(R.id.tvFileName).text = incoming.name
    v.findViewById<MaterialButton>(R.id.btnOk)?.setOnClickListener {
        val strategy = when (v.findViewById<RadioGroup>(R.id.rgOptions).checkedRadioButtonId) {
            R.id.rbReplace -> ConflictStrategy.REPLACE; R.id.rbKeepBoth -> ConflictStrategy.KEEP_BOTH; else -> ConflictStrategy.SKIP
        }
        callback(strategy, v.findViewById<CheckBox>(R.id.cbApplyToAll).isChecked); dialog.dismiss()
    }
    v.findViewById<View>(R.id.btnCancel)?.setOnClickListener { dialog.dismiss() }
    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
fun showDeleteConfirmationDialog(context: Context, items: List<FileModel>, onDelete: (Boolean) -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_delete_confirmation, null)
    val dialog = AlertDialog.Builder(context).setView(v).create()
    v.findViewById<TextView>(R.id.tvTitle)?.text = context.getString(R.string.delete_confirm_msg, items.size)
    v.findViewById<MaterialButton>(R.id.btnAction)?.setOnClickListener { dialog.dismiss(); onDelete(v.findViewById<MaterialCheckBox>(R.id.cbPermanent).isChecked) }
    v.findViewById<View>(R.id.btnCancel)?.setOnClickListener { dialog.dismiss() }
    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
@JvmName("showDeleteConfirmationDialogExt")
fun Context.showDeleteConfirmationDialog(items: List<FileModel>, onDelete: (Boolean) -> Unit) = showDeleteConfirmationDialog(this, items, onDelete)

// --- APK OPS ---
fun showApkDeleteDialog(context: Context, count: Int, onConfirm: () -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_apk_delete, null); val dialog = AlertDialog.Builder(context).setView(v).create()
    v.findViewById<TextView>(R.id.tvMessage).text = context.getString(R.string.delete_confirm_msg, count)
    v.findViewById<View>(R.id.btnOk)?.setOnClickListener { dialog.dismiss(); onConfirm() }
    v.findViewById<View>(R.id.btnCancel)?.setOnClickListener { dialog.dismiss() }
    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
@JvmName("showApkDeleteDialogExt")
fun Context.showApkDeleteDialog(count: Int, onConfirm: () -> Unit) = showApkDeleteDialog(this, count, onConfirm)

fun showApkRenameDialog(context: Context, old: String, onConfirm: (String) -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_apk_rename, null); val dialog = AlertDialog.Builder(context).setView(v).create()
    val et = v.findViewById<TextInputEditText>(R.id.etName); et?.setText(old)
    v.findViewById<View>(R.id.btnOk)?.setOnClickListener { onConfirm(et?.text.toString()); dialog.dismiss() }
    v.findViewById<View>(R.id.btnCancel)?.setOnClickListener { dialog.dismiss() }
    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
@JvmName("showApkRenameDialogExt")
fun Context.showApkRenameDialog(old: String, onConfirm: (String) -> Unit) = showApkRenameDialog(this, old, onConfirm)

fun showApkAddDialog(context: Context, count: Int, onConfirm: () -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_apk_add, null); val dialog = AlertDialog.Builder(context).setView(v).create()
    v.findViewById<TextView>(R.id.tvMessage).text = "Add $count items to APK?"
    v.findViewById<View>(R.id.btnOk)?.setOnClickListener { onConfirm(); dialog.dismiss() }
    v.findViewById<View>(R.id.btnCancel)?.setOnClickListener { dialog.dismiss() }
    dialog.show()
    dialog.window?.let { window ->
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setLayout((context.resources.displayMetrics.widthPixels * 0.90).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}
@JvmName("showApkAddDialogExt")
fun Context.showApkAddDialog(count: Int, onConfirm: () -> Unit) = showApkAddDialog(this, count, onConfirm)

// --- UPDATE / PRO ---
fun showUpdateDialog(context: Context, message: String, isForce: Boolean = false, telegramUrl: String = "", onUpdate: () -> Unit) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_update, null)
    val dialog = AlertDialog.Builder(context).setView(v).setCancelable(!isForce).create()
    
    v.findViewById<TextView>(R.id.tvUpdateMessage).text = message
    v.findViewById<MaterialButton>(R.id.btnUpdateNow)?.setOnClickListener { onUpdate() }
    
    val btnTelegram = v.findViewById<MaterialButton>(R.id.btnUpdateTelegram)
    if (telegramUrl.isNotEmpty()) {
        btnTelegram?.visibility = View.VISIBLE
        btnTelegram?.setOnClickListener {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(telegramUrl))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(context, "فشل فتح التلكرام", Toast.LENGTH_SHORT).show()
            }
        }
    } else {
        btnTelegram?.visibility = View.GONE
    }
    
    val btnLater = v.findViewById<MaterialButton>(R.id.btnUpdateLater)
    if (isForce) {
        btnLater?.visibility = View.GONE
    } else {
        btnLater?.setOnClickListener { dialog.dismiss() }
    }
    
    dialog.show()
    dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.85).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
}
@JvmName("showUpdateDialogExt")
fun Context.showUpdateDialog(message: String, isForce: Boolean = false, telegramUrl: String = "", onUpdate: () -> Unit) = showUpdateDialog(this, message, isForce, telegramUrl, onUpdate)

fun showProLockDialog(context: Context, @StringRes title: Int, @StringRes msg: Int) {
    val v = LayoutInflater.from(context).inflate(R.layout.dialog_pro_lock_lux, null); val dialog = AlertDialog.Builder(context).setView(v).create()
    v.findViewById<TextView>(R.id.tvAlertTitle)?.setText(title)
    v.findViewById<TextView>(R.id.tvAlertMessage)?.setText(msg)
    v.findViewById<View>(R.id.btnSubscribe)?.setOnClickListener { dialog.dismiss() }
    v.findViewById<View>(R.id.btnCancel)?.setOnClickListener { dialog.dismiss() }
    dialog.show(); dialog.window?.setLayout((context.resources.displayMetrics.widthPixels * 0.85).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
}
@JvmName("showProLockDialogExt")
fun Context.showProLockDialog(@StringRes title: Int, @StringRes msg: Int) = showProLockDialog(this, title, msg)

enum class ConflictStrategy { REPLACE, SKIP, KEEP_BOTH }
interface OnTextEnteredListener { fun onTextEntered(text: String) }
