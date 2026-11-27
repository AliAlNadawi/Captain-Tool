package io.captain.tools.ui.dex.utils;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.content.Context;
import android.content.DialogInterface;
import android.view.WindowManager;
import android.widget.TextView;

public class Notify_MT {
	
	public static int cornerRadius = 20;
	
	public static void Notify(Context context, String title_mt, String message_mt, String cancel_mt) {
		try {
			final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context);
			builder.setTitle(title_mt);
			builder.setMessage(message_mt);
			builder.setPositiveButton(cancel_mt, new DialogInterface.OnClickListener() {
				@Override
				public void onClick(DialogInterface dia, int which) {
				}
			});
			
			final AlertDialog alert = builder.show();
			final TextView message = alert.findViewById(android.R.id.message);
			if (message != null) {
				message.setTextIsSelectable(true);
			}
		} catch (WindowManager.BadTokenException e) {
			io.captain.tools.util.ZLog.e("Notify_MT: BadTokenException showing alert", e);
		}
	}
	
	public static void Dlg_Style(MaterialAlertDialogBuilder dialog){
		try{
			dialog.show();
		} catch (WindowManager.BadTokenException ignored){
		}
	}
}
