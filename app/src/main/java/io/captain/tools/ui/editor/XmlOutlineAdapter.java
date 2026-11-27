package io.captain.tools.ui.editor;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import io.captain.tools.R;
import java.util.List;

public class XmlOutlineAdapter extends RecyclerView.Adapter<XmlOutlineAdapter.ViewHolder> {

    public static class XmlNode {
        public String name;
        public int line;
        public int column;
        public int depth;
        public String description;

        public XmlNode(String name, int line, int column, int depth, String description) {
            this.name = name;
            this.line = line;
            this.column = column;
            this.depth = depth;
            this.description = description;
        }
    }

    private final List<XmlNode> nodes;
    private final OnNodeClickListener listener;

    public interface OnNodeClickListener {
        void onNodeClick(XmlNode node);
    }

    public XmlOutlineAdapter(List<XmlNode> nodes, OnNodeClickListener listener) {
        this.nodes = nodes;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_file, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        XmlNode node = nodes.get(position);
        if (node.description != null && !node.description.isEmpty()) {
            holder.tvName.setText(node.name + " (" + node.description + ")");
        } else {
            holder.tvName.setText(node.name);
        }
        
        holder.tvPath.setText("Line " + node.line);
        
        // Adjust indentation based on depth
        int padding = node.depth * 40; 
        holder.itemView.setPadding(padding + 24, 16, 24, 16);
        
        holder.imgIcon.setImageResource(R.drawable.ic_xml);
        holder.imgIcon.setBackground(null);
        
        holder.itemView.setOnClickListener(v -> listener.onNodeClick(node));
    }

    @Override
    public int getItemCount() {
        return nodes.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView tvName;
        TextView tvPath;
        ImageView imgIcon;

        ViewHolder(View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tvFileName);
            tvPath = itemView.findViewById(R.id.tvFilePath);
            imgIcon = itemView.findViewById(R.id.imgIcon);
        }
    }
}
