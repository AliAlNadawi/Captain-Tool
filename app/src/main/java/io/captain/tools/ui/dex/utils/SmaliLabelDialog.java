package io.captain.tools.ui.dex.utils;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import io.captain.tools.R;
import io.captain.tools.ui.dex.FastScrollerRecyclerView;

import android.text.*;
import android.text.style.*;

public class SmaliLabelDialog extends Dialog {
    private final LabelAdapter adapter;
	private final List<String> originalItems;
	private final int highlightLineNumber;
    private OnLabelClickListener labelClickListener;
	
	private String currentQuery = "";
	
	
	public SmaliLabelDialog(Context context, List<String> items, String query, int editorLineNumber) {
		super(context);
		this.originalItems = new ArrayList<>(items);
		this.highlightLineNumber = editorLineNumber + 1;

        RecyclerView recyclerView = new FastScrollerRecyclerView(context);
		recyclerView.setLayoutParams(new ViewGroup.LayoutParams(
		ViewGroup.LayoutParams.MATCH_PARENT,
		ViewGroup.LayoutParams.WRAP_CONTENT
		));
		recyclerView.setLayoutManager(new LinearLayoutManager(context));
		
		adapter = new LabelAdapter();
		recyclerView.setAdapter(adapter);
		
		updateFilter(query);
		setContentView(recyclerView);
	}
	
	private class LabelAdapter extends RecyclerView.Adapter<LabelAdapter.ViewHolder> {
		private List<String> filteredItems = new ArrayList<>();
		
		class ViewHolder extends RecyclerView.ViewHolder {
			TextView textView;
			LinearLayout container;
			
			ViewHolder(View itemView) {
				super(itemView);
				textView = itemView.findViewById(R.id.result_item_label);
				container = itemView.findViewById(R.id.item_container);
				
				container.setOnClickListener(new View.OnClickListener() {
					@Override
					public void onClick(View v) {
						if (labelClickListener != null) {
							labelClickListener.onLabelClick(filteredItems.get(getAdapterPosition()));
						}
					}
				});
			}
		}
		
		@NonNull
		@Override
		public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
			View view = LayoutInflater.from(parent.getContext())
			.inflate(R.layout.item_elite_dex_goto, parent, false);
			return new ViewHolder(view);
		}
		
		@Override
		public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
			String item = filteredItems.get(position);
			int lineNumber = extractLineNumber(item);

			SpannableString spannable = new SpannableString(item);
			
			if (lineNumber == highlightLineNumber) {
                int highlightColor = 0xFF42A5F5;
                spannable.setSpan(new ForegroundColorSpan(highlightColor),
				0, item.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
			}
			
			if (!TextUtils.isEmpty(currentQuery)) {
				String lowerItem = item.toLowerCase();
				String lowerQuery = currentQuery.toLowerCase();
				int index = lowerItem.indexOf(lowerQuery);
				
				while (index >= 0) {
					spannable.setSpan(new StyleSpan(Typeface.BOLD), 
					index, index + currentQuery.length(), 
					Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
					index = lowerItem.indexOf(lowerQuery, index + currentQuery.length());
				}
			}
			
			holder.textView.setText(spannable);
		}
		
		
		@Override
		public int getItemCount() {
			return filteredItems.size();
		}
		
		@SuppressLint("NotifyDataSetChanged")
        void updateItems(List<String> items) {
			filteredItems = new ArrayList<>(items);
			notifyDataSetChanged();
		}
	}
	
	private int extractLineNumber(String item) {
		try {
			return Integer.parseInt(item.substring(1, item.indexOf(']')));
		} catch (Exception e) {
			return -1;
		}
	}
	
	public void updateFilter(String query) {
		this.currentQuery = query != null ? query : "";
		List<String> filtered = new ArrayList<>();
		if (TextUtils.isEmpty(query)) {
			filtered.addAll(originalItems);
		} else {
			for (String item : originalItems) {
				if (item.toLowerCase().contains(query.toLowerCase())) {
					filtered.add(item);
				}
			}
		}
		adapter.updateItems(filtered);
	}
	
	public void setOnLabelClickListener(OnLabelClickListener listener) {
		this.labelClickListener = listener;
	}
	
	public interface OnLabelClickListener {
		void onLabelClick(String selectedLabel);
	}
}
