package io.captain.tools.ui.editor;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.List;
import io.captain.tools.R;
import io.captain.tools.model.HistoryItem;

public class HistoryDropdownAdapter extends ArrayAdapter<HistoryItem> {

    public interface OnHistoryActionListener {
        void onDelete(HistoryItem item);
    }

    private final OnHistoryActionListener actionListener;

    public HistoryDropdownAdapter(@NonNull Context context, @NonNull List<HistoryItem> items, OnHistoryActionListener listener) {
        super(context, 0, items);
        this.actionListener = listener;
    }

    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
        if (convertView == null) {
            convertView = LayoutInflater.from(getContext()).inflate(R.layout.item_history_dropdown, parent, false);
        }

        HistoryItem item = getItem(position);
        if (item != null) {
            TextView tv = convertView.findViewById(R.id.tvHistoryTitle);
            tv.setText(item.title);

            ImageView btnDelete = convertView.findViewById(R.id.btnDeleteHistory);
            btnDelete.setOnClickListener(v -> {
                if (actionListener != null) {
                    actionListener.onDelete(item);
                    notifyDataSetChanged();
                }
            });
        }

        return convertView;
    }
}

