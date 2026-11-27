package io.captain.tools.ui.dex.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import io.captain.tools.R;

public class HeaderAdapter extends RecyclerView.Adapter<HeaderAdapter.ViewHolder> {
    private final String title;
    private OnMenuClickListener menuClickListener;

    public HeaderAdapter(String title) {
        this.title = title;
    }

    public HeaderAdapter(String title, OnMenuClickListener menuClickListener) {
        this.title = title;
        this.menuClickListener = menuClickListener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_elite_dex_header, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.title.setText(title);
        if (menuClickListener != null) {
            holder.menu.setVisibility(View.VISIBLE);
            holder.menu.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    menuClickListener.onMenuClick(v);
                }
            });
        } else {
            holder.menu.setVisibility(View.GONE);
        }
    }

    @Override
    public int getItemCount() {
        return 1;
    }

    public interface OnMenuClickListener {
        void onMenuClick(View view);
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView title;
        ImageView menu;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.header_title);
            menu = itemView.findViewById(R.id.header_menu);
        }
    }
}
