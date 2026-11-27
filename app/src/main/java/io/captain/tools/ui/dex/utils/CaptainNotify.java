package io.captain.tools.ui.dex.utils;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.content.Context;
import android.content.DialogInterface;
import android.view.WindowManager;
import android.widget.TextView;

public class CaptainNotify {
	
	public static int cornerRadius = 20;
	
	public static void show(Context context, String title, String messageText, String buttonText) {
		try {
			final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context);
			builder.setTitle(title);
			builder.setMessage(messageText);
			builder.setPositiveButton(buttonText, new DialogInterface.OnClickListener() {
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
			io.captain.tools.util.ZLog.e("CaptainNotify: BadTokenException showing alert", e);
		}
	}
	
	public static void styleAndShow(MaterialAlertDialogBuilder dialog){
		try{
			dialog.show();
		} catch (WindowManager.BadTokenException ignored){
		}
	}
}
