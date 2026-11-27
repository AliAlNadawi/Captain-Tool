package io.captain.tools.ui.editor;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import io.captain.tools.R;

public class GoToLineDialogFragment extends DialogFragment {

    public interface OnGoToLineListener {
        void onGoToLine(int line);
    }

    private OnGoToLineListener listener;

    public void setOnGoToLineListener(OnGoToLineListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_goto_line, null);
        EditText et = v.findViewById(R.id.etLineNumber);

        return new AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
                .setTitle(R.string.go_to_line)
                .setView(v)
                .setPositiveButton(R.string.go, (d, w) -> {
                    try {
                        String input = et.getText().toString();
                        if (!input.isEmpty() && listener != null) {
                            listener.onGoToLine(Integer.parseInt(input));
                        }
                    } catch (Exception ignored) {}
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
    }
}
