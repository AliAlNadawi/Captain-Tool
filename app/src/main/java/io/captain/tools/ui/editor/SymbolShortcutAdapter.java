package io.captain.tools.ui.editor;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import io.captain.tools.R;

public class SymbolShortcutAdapter extends RecyclerView.Adapter<SymbolShortcutAdapter.ViewHolder> {

    private final String[] symbols;
    private final OnSymbolClickListener listener;

    public interface OnSymbolClickListener {
        void onSymbolClick(String symbol);
    }

    public SymbolShortcutAdapter(String[] symbols, OnSymbolClickListener listener) {
        this.symbols = symbols;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_symbol_shortcut, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String symbol = symbols[position];
        holder.tvSymbol.setText(symbol);
        holder.itemView.setOnClickListener(v -> listener.onSymbolClick(symbol));
    }

    @Override
    public int getItemCount() {
        return symbols.length;
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvSymbol;

        ViewHolder(View itemView) {
            super(itemView);
            tvSymbol = itemView.findViewById(R.id.tvSymbol);
        }
    }
}
