package io.captain.tools.ui.dex;

import android.content.Context;
import android.graphics.Color;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Toast;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.rosemoe.sora.event.EventReceiver;
import io.github.rosemoe.sora.event.HandleStateChangeEvent;
import io.github.rosemoe.sora.event.LongPressEvent;
import io.github.rosemoe.sora.event.ScrollEvent;
import io.github.rosemoe.sora.event.SelectionChangeEvent;
import io.github.rosemoe.sora.event.Unsubscribe;
import io.github.rosemoe.sora.text.Content;
import io.github.rosemoe.sora.text.Cursor;
import io.github.rosemoe.sora.widget.CodeEditor;
import io.github.rosemoe.sora.widget.EditorTouchEventHandler;
import io.github.rosemoe.sora.widget.component.EditorTextActionWindow;

import io.captain.tools.R;

public class TextActionWindow extends EditorTextActionWindow implements View.OnLongClickListener, View.OnClickListener {
	private static final long DISPLAY_DELAY = 200;
	private ItemClickCallBack actionCallback;
	private ImageButton copyButton;
	private ImageButton cutButton;
	private CodeEditor codeEditor;
	private boolean isEnabled;
	private String extractedTextWithLAndSemiColon;
	private ImageButton gotoButton;
	private EditorTouchEventHandler touchEventHandler;
	private int lastEventCause;
	private long lastScrollTime;
	private ImageButton longSelectButton;
	private ImageButton pasteButton;
	private View rootView;
	private ImageButton selectAllButton;
	private String selectedText;
	private ImageButton translateButton;
	private ImageButton commentButton;
	private ImageButton shareButton;
	private ImageButton openLinkButton;
	private ImageButton customizeButton;
	private ImageButton deleteButton;
	
	private Map<String, ImageButton> buttonMap = new HashMap<>();
	private ArrayList<String> menuItems = new ArrayList<>();
	private static final Set<String> VALID_TLDS = new HashSet<>();
	
	static {
		VALID_TLDS.add("com");
		VALID_TLDS.add("org");
		VALID_TLDS.add("net");
		VALID_TLDS.add("in");
		VALID_TLDS.add("cn");
		VALID_TLDS.add("io");
		VALID_TLDS.add("co");
		VALID_TLDS.add("ai");
	}
	
	
	public interface ItemClickCallBack {
		void onClickGoTo(View view, String text);
		void onClickTranslate(View view, String text);
		void onLongClickTranslate(View view);
	}
	
	public TextActionWindow(CodeEditor codeEditor) {
		this(codeEditor, null);
	}
	
	public TextActionWindow(final CodeEditor codeEditor, ItemClickCallBack actionCallback) {
		super(codeEditor);
		this.isEnabled = true;
		this.extractedTextWithLAndSemiColon = "";
		this.selectedText = null;
		this.codeEditor = codeEditor;
		this.actionCallback = actionCallback;
		this.touchEventHandler = codeEditor.getEventHandler();
		
		FrameLayout rootContainer = new FrameLayout(codeEditor.getContext());
		this.rootView = rootContainer;
		
		loadMenuItemsFromJson();
		
		initializeButtons(rootContainer);
		
		GradientDrawable backgroundDrawable = new GradientDrawable();
		backgroundDrawable.setCornerRadius(codeEditor.getDpUnit() * 5.0f);
		backgroundDrawable.setColor(Color.parseColor("#252525"));
		rootContainer.setBackground(backgroundDrawable);
		rootContainer.setElevation(codeEditor.getDpUnit() * 4.0f);
		
		setContentView(rootContainer);
		setSize(0, (int) (this.codeEditor.getDpUnit() * 48.0f));
		
		updateButtonStates();
		
		codeEditor.subscribeEvent(SelectionChangeEvent.class, new EventReceiver<SelectionChangeEvent>() {
			@Override
			public void onReceive(SelectionChangeEvent event, Unsubscribe unsubscribe) {
				onSelectionChanged(codeEditor, event, unsubscribe);
			}
		});
		
		codeEditor.subscribeEvent(ScrollEvent.class, new EventReceiver<ScrollEvent>() {
			@Override
			public void onReceive(ScrollEvent event, Unsubscribe unsubscribe) {
				onScrollEvent(event, unsubscribe);
			}
		});
		
		codeEditor.subscribeEvent(HandleStateChangeEvent.class, new EventReceiver<HandleStateChangeEvent>() {
			@Override
			public void onReceive(HandleStateChangeEvent event, Unsubscribe unsubscribe) {
				onHandleStateChanged(event, unsubscribe);
			}
		});
		
		codeEditor.subscribeEvent(LongPressEvent.class, new EventReceiver<LongPressEvent>() {
			@Override
			public void onReceive(LongPressEvent event, Unsubscribe unsubscribe) {
				onLongPressEvent(codeEditor, event, unsubscribe);
			}
		});
		
	}
	
	private void loadMenuItemsFromJson() {
		SharedPreferences prefs = codeEditor.getContext()
		.getSharedPreferences("editor_prefs", Context.MODE_PRIVATE);
		
		String jsonConfig = prefs.getString("menu_order", null);
		
		if (jsonConfig == null) {
			jsonConfig = 
			"[" +
			"{\"id\":\"panel_btn_select_all\",\"title\":\"Select All\",\"disabled\":false}," +
			"{\"id\":\"panel_btn_copy\",\"title\":\"Copy\",\"disabled\":false}," +
			"{\"id\":\"panel_btn_paste\",\"title\":\"Paste\",\"disabled\":false}," +
			"{\"id\":\"goto_btn\",\"title\":\"Go To\",\"disabled\":false}," +
			"{\"id\":\"translate_btn\",\"title\":\"Translate\",\"disabled\":false}," +
			"{\"id\":\"panel_btn_cut\",\"title\":\"Cut\",\"disabled\":false}," +
			"{\"id\":\"comment_btn\",\"title\":\"Toggle comment\",\"disabled\":false}," +
			"{\"id\":\"openLink_btn\",\"title\":\"Open link\",\"disabled\":false}," +
			"{\"id\":\"share_btn\",\"title\":\"Share\",\"disabled\":false}," +
			"{\"id\":\"panel_btn_long_select\",\"title\":\"Long Select\",\"disabled\":false}," +
			"{\"id\":\"delete_btn\",\"title\":\"Delete\",\"disabled\":false}" +
			"]";
			prefs.edit().putString("menu_order", jsonConfig).apply();
		}
		
		try {
			JSONArray jsonArray = new JSONArray(jsonConfig);
			menuItems.clear();
			
			for (int i = 0; i < jsonArray.length(); i++) {
				JSONObject item = jsonArray.getJSONObject(i);
				if (!item.optBoolean("disabled", false)) {
					menuItems.add(item.getString("id"));
				}
			}
		} catch (Exception e) {
			menuItems.clear();
			menuItems.add("panel_btn_select_all");
			menuItems.add("panel_btn_copy");
			menuItems.add("panel_btn_paste");
			menuItems.add("goto_btn");
			menuItems.add("translate_btn");
			menuItems.add("panel_btn_cut");
			menuItems.add("comment_btn");
			menuItems.add("openLink_btn");
			menuItems.add("share_btn");
			menuItems.add("panel_btn_long_select");
			menuItems.add("delete_btn");
		}
	}
	
	private void initializeButtons(ViewGroup parent) {
		parent.removeAllViews();
		Context context = codeEditor.getContext();
		
		HorizontalScrollView scrollView = new HorizontalScrollView(context);
		LinearLayout container = new LinearLayout(context);
		container.setOrientation(LinearLayout.HORIZONTAL);
		container.setGravity(Gravity.CENTER_VERTICAL);
		scrollView.addView(container);
		parent.addView(scrollView);
		
		TypedValue outValue = new TypedValue();
		context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
		
		int buttonSize = (int) (45 * codeEditor.getDpUnit());
		LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(buttonSize, buttonSize);
		
		Map<String, ButtonConfig> allButtons = new HashMap<>();
		allButtons.put("panel_btn_select_all", new ButtonConfig(R.drawable.ic_selectall_mt, R.string.select_all));
		allButtons.put("panel_btn_copy", new ButtonConfig(R.drawable.ic_copy_mt, R.string.copy));
		allButtons.put("panel_btn_paste", new ButtonConfig(R.drawable.ic_paste_mt, R.string.paste));
		allButtons.put("goto_btn", new ButtonConfig(R.drawable.ic_goto_mt, R.string.go_to));
		allButtons.put("translate_btn", new ButtonConfig(R.drawable.ic_translate_mt, R.string.translate));
		allButtons.put("panel_btn_cut", new ButtonConfig(R.drawable.ic_cut_mt, R.string.cut));
		allButtons.put("comment_btn", new ButtonConfig(R.drawable.ic_hash_mt, R.string.comment));
		allButtons.put("openLink_btn", new ButtonConfig(R.drawable.ic_link_mt, R.string.link));
		allButtons.put("share_btn", new ButtonConfig(R.drawable.ic_share_mt, R.string.share));
		allButtons.put("panel_btn_long_select", new ButtonConfig(R.drawable.ic_text_select_start_mt, R.string.long_select));
		allButtons.put("delete_btn", new ButtonConfig(R.drawable.ic_delete_mt, R.string.delete));
		
		for (String buttonId : menuItems) {
			ButtonConfig config = allButtons.get(buttonId);
			if (config == null) {
				continue;
			}
			
			ImageButton button = new ImageButton(context);
			button.setTag(buttonId);
			button.setLayoutParams(params);
			button.setBackgroundResource(outValue.resourceId);
			button.setImageResource(config.iconRes);
			button.setImageTintList(ColorStateList.valueOf(Color.WHITE));
			button.setOnClickListener(this);
			
			if ("translate_btn".equals(buttonId)) {
				button.setOnLongClickListener(this);
			}
			
			container.addView(button);
			buttonMap.put(buttonId, button);
			
			setTooltipText(button, context.getString(config.tooltipRes));
		}
		
		this.selectAllButton = buttonMap.get("panel_btn_select_all");
		this.copyButton = buttonMap.get("panel_btn_copy");
		this.pasteButton = buttonMap.get("panel_btn_paste"); 
		this.gotoButton = buttonMap.get("goto_btn");
		this.translateButton = buttonMap.get("translate_btn");
		this.cutButton = buttonMap.get("panel_btn_cut");
		this.longSelectButton = buttonMap.get("panel_btn_long_select");
		this.commentButton = buttonMap.get("comment_btn");
		this.openLinkButton = buttonMap.get("openLink_btn");
		this.shareButton = buttonMap.get("share_btn");
		this.deleteButton = buttonMap.get("delete_btn");
	}
	
	private static class ButtonConfig {
		final int iconRes;
		final int tooltipRes;
		
		ButtonConfig(int iconRes, int tooltipRes) {
			this.iconRes = iconRes;
			this.tooltipRes = tooltipRes;
		}
	}
	
	public void setTooltipText(View view, String tooltipText) {
		if (view != null && Build.VERSION.SDK_INT >= 26) {
			TooltipCompat.setTooltipText(view, tooltipText);
		}
	}
	
	
	@Override
	public void onClick(View view) {
		String buttonId = (String) view.getTag();
		Cursor cursor = this.codeEditor.getCursor();
		if (buttonId == null) return;
		
		switch (buttonId) {
			case "panel_btn_select_all":
			this.codeEditor.selectAll();
			break;
			case "panel_btn_cut":
			if (cursor.isSelected()) {
				this.codeEditor.cutText();
			}
			break;
			case "panel_btn_copy":
			this.codeEditor.copyText();
			this.codeEditor.setSelection(cursor.getRightLine(), cursor.getRightColumn());
			break;
			case "panel_btn_paste":
			this.codeEditor.pasteText();
			this.codeEditor.setSelection(cursor.getRightLine(), cursor.getRightColumn());
			break;
			case "panel_btn_long_select":
			this.codeEditor.beginLongSelect();
			break;
			case "goto_btn":
			if (actionCallback != null) this.actionCallback.onClickGoTo(view, this.extractedTextWithLAndSemiColon);
			break;
			case "comment_btn" :
			toggleComment();
			break;
			case "delete_btn" :
			this.codeEditor.deleteText();
			break;
			case "share_btn" :
			if (cursor.isSelected()) {
				String selectedText = getSelectedText(this.codeEditor.getText(), cursor.getLeft(), cursor.getRight());
				this.selectedText = selectedText;
				if (selectedText != null) {
					try{
						Intent shareIntent = new Intent(Intent.ACTION_SEND);
						shareIntent.setType("text/plain");
						shareIntent.putExtra(Intent.EXTRA_TEXT, selectedText);
						codeEditor.getContext().startActivity(Intent.createChooser(shareIntent, "Share Text"));
					}catch(Exception e){}
				}
			}
			break;
			case "openLink_btn" :
			if (cursor.isSelected()) {
				String selectedText = getSelectedText(this.codeEditor.getText(), cursor.getLeft(), cursor.getRight());
				this.selectedText = selectedText;
				if (selectedText != null) {
					openLinkInBrowser(codeEditor.getContext(), selectedText);
				}
			}
			break;
			case "translate_btn":
			if (cursor.isSelected()) {
				String selectedText = getSelectedText(this.codeEditor.getText(), cursor.getLeft(), cursor.getRight());
				this.selectedText = selectedText;
				if (selectedText != null && actionCallback != null) {
					this.actionCallback.onClickTranslate(view, selectedText);
				}
			}
			break;
		}
		dismiss();
	}
	
	@Override
	public boolean onLongClick(View view) {
		String buttonId = (String) view.getTag();
		if (buttonId != null && buttonId.equals("translate_btn")) {
			if (actionCallback != null) this.actionCallback.onLongClickTranslate(view);
			dismiss();
			return true;
		}
		return false;
	}
	
	private void onScrollEvent(ScrollEvent scrollEvent, Unsubscribe unsubscribe) {
		long lastScrollTime = this.lastScrollTime;
		long currentTime = System.currentTimeMillis();
		this.lastScrollTime = currentTime;
		if (currentTime - lastScrollTime >= DISPLAY_DELAY || this.lastEventCause == 6) {
			return;
		}
		postDisplayWindow();
	}
	
	private void onHandleStateChanged(HandleStateChangeEvent handleStateChangeEvent, Unsubscribe unsubscribe) {
		if (handleStateChangeEvent.isHeld()) {
			postDisplayWindow();
		}
	}
	
	private void onLongPressEvent(CodeEditor codeEditor, LongPressEvent longPressEvent, Unsubscribe unsubscribe) {
		if (codeEditor.getCursor().isSelected() && this.lastEventCause == 6) {
			int index = longPressEvent.getIndex();
			if (index >= codeEditor.getCursor().getLeft() && index <= codeEditor.getCursor().getRight()) {
				this.lastEventCause = 0;
				displayWindow();
			}
			longPressEvent.intercept(2);
		}
	}
	
	private void onSelectionChanged(CodeEditor codeEditor, SelectionChangeEvent selectionChangeEvent, Unsubscribe unsubscribe) {
		updateButtonStates();
		
		int line = codeEditor.getCursor().getLeftLine();
		int column = codeEditor.getCursor().getLeftColumn();
		
		String lineText = codeEditor.getText().getLine(line).toString();
		String extractedText = extractTextWithLAndSemiColon(lineText, column);
		
		if ("NotAvailable".equals(extractedText)) {
			if(column != 1){
				extractedText = extractSmaliLabel(lineText, (column - 1));
			} else {
				extractedText = extractSmaliLabel(lineText, column);
			}
		}
		this.extractedTextWithLAndSemiColon = extractedText;
        
		if (gotoButton != null) {
			gotoButton.setVisibility("NotAvailable".equals(extractedText) ? View.GONE : View.VISIBLE);
		}
	}
	
	private void updateButtonStates() {
		updatePasteButtonState();
		updateCopyButtonVisibility();
		updateTranslateButtonVisibility();
		updatePasteButtonVisibility();
		updateCutButtonVisibility();
		updateLongSelectButtonVisibility();
		updateDeleteButtonVisibility();
		updateShareButtonVisibility();
		updateOpenLinkButtonVisibility();
		updateCommentButtonVisibility();
	}
	
	private void updatePasteButtonState() {
		this.pasteButton.setEnabled(this.codeEditor.hasClip());
	}
	
	private void updateCopyButtonVisibility() {
		int visibility;
		if (this.codeEditor.getCursor().isSelected()) {
			visibility = View.VISIBLE;
		} else {
			visibility = View.GONE;
		}
		if(copyButton != null){
			this.copyButton.setVisibility(visibility);
		}
	}
	
	private void updateOpenLinkButtonVisibility() {
		int visibility;
		Cursor cursor = this.codeEditor.getCursor();
		
		if (cursor.isSelected()) {
			String selectedText = getSelectedText(this.codeEditor.getText(), cursor.getLeft(), cursor.getRight());
			if(isLink(selectedText)){
				visibility = View.VISIBLE;
			} else {
				visibility = View.GONE;
			}
		} else {
			visibility = View.GONE;
		}
		if(openLinkButton != null){
			this.openLinkButton.setVisibility(visibility);
		}
	}
	
	private void updateDeleteButtonVisibility() {
		int visibility;
		if (this.codeEditor.getCursor().isSelected() && this.codeEditor.isEditable()) {
			visibility = View.VISIBLE;
		} else {
			visibility = View.GONE;
		}
		if(deleteButton != null){
			this.deleteButton.setVisibility(visibility);
		}
	}
	
	private void updateCommentButtonVisibility(){
		int visibility;
		if (this.codeEditor.isEditable()) {
			visibility = View.VISIBLE;
		} else {
			visibility = View.GONE;
		}
		if(commentButton != null){
			this.commentButton.setVisibility(visibility);
		}
	}
	
	private void updateShareButtonVisibility() {
		int visibility;
		if (this.codeEditor.getCursor().isSelected()) {
			visibility = View.VISIBLE;
		} else {
			visibility = View.GONE;
		}
		if(shareButton != null){
			this.shareButton.setVisibility(visibility);
		}
	}
	
	private void updateTranslateButtonVisibility() {
		int visibility;
		if (this.codeEditor.getCursor().isSelected()) {
			visibility = View.VISIBLE;
		} else {
			visibility = View.GONE;
		}
		if(translateButton != null){
			this.translateButton.setVisibility(visibility);
		}
	}
	
	private void updatePasteButtonVisibility() {
		int visibility;
		if (this.codeEditor.isEditable()) {
			visibility = View.VISIBLE;
		} else {
			visibility = View.GONE;
		}
		if(pasteButton != null){
			this.pasteButton.setVisibility(visibility);
		}
	}
	
	
	private void updateCutButtonVisibility() {
		int visibility;
		boolean isSelected = this.codeEditor.getCursor().isSelected();
		boolean isEditable = this.codeEditor.isEditable();
		
		if (isSelected && isEditable) {
			visibility = View.VISIBLE;
		} else {
			visibility = View.GONE;
		}
		this.cutButton.setVisibility(visibility);
	}
	
	
	private void updateLongSelectButtonVisibility() {
		if(longSelectButton != null){
			if (this.codeEditor.getCursor().isSelected()) {
				this.longSelectButton.setVisibility(View.GONE);
			} else {
				this.longSelectButton.setVisibility(View.VISIBLE);
			}
		}
	}
	
	public void toggleComment() {
		final CodeEditor editor = this.codeEditor;
		final Content text = editor.getText();
		final Cursor cursor = editor.getCursor();
		
		text.beginBatchEdit();
		try {
			if (cursor.isSelected()) {
				int startLine = cursor.getLeftLine();
				int endLine = cursor.getRightLine();
				
				boolean allCommented = true;
				int[] firstCharPositions = new int[endLine - startLine + 1];
				
				for (int i = 0, line = startLine; line <= endLine; line++, i++) {
					String lineStr = text.getLineString(line);
					firstCharPositions[i] = getFirstNonWhitespace(lineStr);
					
					if (firstCharPositions[i] < lineStr.length() && 
					lineStr.charAt(firstCharPositions[i]) != '#') {
						allCommented = false;
					}
				}
				
				for (int i = 0, line = startLine; line <= endLine; line++, i++) {
					int firstCharPos = firstCharPositions[i];
					String lineStr = text.getLineString(line);
					
					if (firstCharPos >= lineStr.length()) continue;
					
					if (allCommented) {
						if (lineStr.charAt(firstCharPos) == '#') {
							int endPos = firstCharPos + 1;
							if (endPos < lineStr.length() && lineStr.charAt(endPos) == ' ') {
								endPos++;
							}
							text.delete(line, firstCharPos, line, endPos);
						}
					} else {
						if (lineStr.charAt(firstCharPos) != '#') {
							text.insert(line, firstCharPos, "# ");
						}
					}
				}
				
				editor.setSelectionRegion(startLine, 0, endLine, text.getColumnCount(endLine));
			} else {
				int line = cursor.getLeftLine();
				String lineStr = text.getLineString(line);
				int firstCharPos = getFirstNonWhitespace(lineStr);
				
				if (firstCharPos < lineStr.length()) {
					if (lineStr.charAt(firstCharPos) == '#') {
						int endPos = firstCharPos + 1;
						if (endPos < lineStr.length() && lineStr.charAt(endPos) == ' ') {
							endPos++;
						}
						text.delete(line, firstCharPos, line, endPos);
					} else {
						text.insert(line, firstCharPos, "# ");
					}
				}
			}
		} finally {
			text.endBatchEdit();
		}
	}
	
	private int getFirstNonWhitespace(String line) {
		for (int i = 0; i < line.length(); i++) {
			char c = line.charAt(i);
			if (c != ' ' && c != '\t') {
				return i;
			}
		}
		return line.length();
	}
	
	
	public static void openLinkInBrowser(Context context, String url) {
		if (context == null || TextUtils.isEmpty(url)) {
			return;
		}
		String normalizedUrl = normalizeUrl(url);
		if (normalizedUrl == null) {
			return;
		}
		try {
			Intent intent = new Intent(Intent.ACTION_VIEW);
			intent.setData(Uri.parse(normalizedUrl));
			context.startActivity(intent);
		} catch (Exception e) {
			Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show();
		}
	}
	
	protected String getSelectedText(@NonNull CharSequence charSequence, int start, int end) {
		if (end < start) {
			return null;
		}
		return charSequence instanceof Content ? ((Content) charSequence).substring(start, end) : charSequence.subSequence(start, end).toString();
	}
	
	private void postDisplayWindow() {
		if (isShowing()) {
			dismiss();
			if (this.codeEditor.getCursor().isSelected()) {
				this.codeEditor.postDelayedInLifecycle(new Runnable() {
					@Override
					public void run() {
						if (!TextActionWindow.this.touchEventHandler.hasAnyHeldHandle() && !TextActionWindow.this.codeEditor.getSnippetController().isInSnippet() && System.currentTimeMillis() - TextActionWindow.this.lastScrollTime > DISPLAY_DELAY && TextActionWindow.this.codeEditor.getScroller().isFinished()) {
							TextActionWindow.this.displayWindow();
						} else {
							TextActionWindow.this.codeEditor.postDelayedInLifecycle(this, DISPLAY_DELAY);
						}
					}
				}, DISPLAY_DELAY);
			}
		}
	}
	
	public String extractTextWithLAndSemiColon(String text, int position) {
		Matcher matcher = Pattern.compile("(L(?:[^;L]|L(?!\\w*/))+(?:/[^;L]|L(?!\\w*/))*;)").matcher(text);
		while (matcher.find()) {
			if (matcher.start() <= position && position < matcher.end()) {
				return matcher.group();
			}
		}
		
		Matcher matcher2 = Pattern.compile(";->([^:()]+):|;->([^()]+)\\(([^)]*)\\)").matcher(text);
		if (matcher2.find()) {
			if ((matcher2.start(1) == -1 || matcher2.start(1) - 2 > position || position >= matcher2.end(1)) && 
			(matcher2.start(2) == -1 || matcher2.start(2) - 2 > position || position >= matcher2.end(2))) {
				return (matcher2.start(3) == -1 || text.charAt(matcher2.start(3) - 1) == '(' || 
				text.charAt(matcher2.start(3) - 1) == ':' || position != matcher2.start(3) - 1) ? 
				"NotAvailable" : matcher2.group(3);
			}
			int lastSpaceIndex = text.lastIndexOf(32, Math.max(matcher2.start(1), matcher2.start(2)) - 2);
			return lastSpaceIndex != -1 ? text.substring(lastSpaceIndex + 1) : "NotAvailable";
		}
		return "NotAvailable";
	}
	
	public static String extractSmaliLabel(String text, int position) {
		if (text == null || text.isEmpty() || position < 0 || position >= text.length()) {
			return "NotAvailable";
		}
		
		int lineStart = position;
		while (lineStart > 0 && text.charAt(lineStart-1) != '\n') lineStart--;
		int lineEnd = position;
		while (lineEnd < text.length() && text.charAt(lineEnd) != '\n') lineEnd++;
		String currentLine = text.substring(lineStart, lineEnd).trim();
		
		if (currentLine.startsWith(".field") || 
		currentLine.matches("^[is]?[g|p]et(-\\w+)?\\s.*") ||
		currentLine.matches("^\\s*L[^;]+;->\\w+:")) {
			return "NotAvailable";
		}
		
		Pattern pattern = Pattern.compile("(:[a-zA-Z_0-9]+)");
		Matcher matcher = pattern.matcher(text);
		
		while (matcher.find()) {
			int start = matcher.start();
			int end = matcher.end();
			
			while (end < text.length() && !Character.isWhitespace(text.charAt(end))) {
				end++;
			}
			
			if (position >= start && position < end) {
				return text.substring(start, Math.min(end, text.length()));
			}
		}
		
		Matcher lineMatcher = pattern.matcher(currentLine);
		if (lineMatcher.find()) {
			return lineMatcher.group();
		}
		
		return "NotAvailable";
	}
	
	public static boolean isLink(String text) {
		if (TextUtils.isEmpty(text)) {
			return false;
		}
		
		String urlRegex = "^(https?|ftp)://[\\w.-]+(\\.[a-zA-Z]{2,})+[/\\w.-]*$";
		String domainRegex = "^([\\w-]+\\.)+([a-zA-Z]{2,})$";
		
		Pattern urlPattern = Pattern.compile(urlRegex, Pattern.CASE_INSENSITIVE);
		Pattern domainPattern = Pattern.compile(domainRegex, Pattern.CASE_INSENSITIVE);
		
		if (urlPattern.matcher(text).matches()) {
			return true;
		}
		
		if (domainPattern.matcher(text).matches()) {
			String tld = text.substring(text.lastIndexOf('.') + 1).toLowerCase();
			return VALID_TLDS.contains(tld);
		}
		
		if (text.toLowerCase().startsWith("www.")) {
			String rest = text.substring(4);
			if (domainPattern.matcher(rest).matches()) {
				String tld = rest.substring(rest.lastIndexOf('.') + 1).toLowerCase();
				return VALID_TLDS.contains(tld);
			}
		}
		
		return false;
	}
	
	public static String normalizeUrl(String text) {
		if (TextUtils.isEmpty(text)) {
			return null;
		}
		
		if (text.toLowerCase().startsWith("http://") || 
		text.toLowerCase().startsWith("https://")) {
			return text;
		}
		
		if (text.toLowerCase().startsWith("www.")) {
			return "http://" + text;
		}
		
		if (isLink(text) && text.contains(".")) {
			return "http://" + text;
		}
		
		return null;
	}
	
	public static void applyRippleEffect(View view, String backgroundColor, String strokeColor, double cornerRadius, double strokeWidth, String rippleColor) {
		GradientDrawable gradientDrawable = new GradientDrawable();
		gradientDrawable.setColor(Color.parseColor(backgroundColor));
		gradientDrawable.setCornerRadius((float) cornerRadius);
		gradientDrawable.setStroke((int) strokeWidth, Color.parseColor("#" + rippleColor.replace("#", "")));
		view.setBackground(new RippleDrawable(new ColorStateList(new int[][]{new int[0]}, new int[]{Color.parseColor("#FF757575")}), gradientDrawable, null));
		view.setElevation(5.0f);
	}
}
