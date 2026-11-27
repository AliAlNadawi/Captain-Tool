package io.captain.tools.ui.editor;

import android.os.Bundle;
import android.view.View;
import android.webkit.WebView;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import io.captain.tools.R;
import io.captain.tools.ui.common.BaseActivity;

public class MarkdownPreviewActivity extends BaseActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        androidx.activity.EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_markdown_preview);

        View mainView = findViewById(R.id.markdown_preview_main);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mainView, (v, insets) -> {
            androidx.core.graphics.Insets sb = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars());
            v.setPadding(sb.left, sb.top, sb.right, 0);
            return insets;
        });

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(R.string.markdown_preview);
        }

        String content = getIntent().getStringExtra("content");
        WebView webView = findViewById(R.id.webView);
        
        // Very basic markdown to HTML conversion (Phase 3)
        // In a real pro app we would use a library like Flexmark or Markwon
        String html = "<html><head><style>" +
                "body { background-color: #121212; color: #EEEEEE; padding: 16px; font-family: sans-serif; }" +
                "h1, h2, h3 { color: #80D8FF; }" +
                "code { background-color: #252525; padding: 2px 4px; border-radius: 4px; }" +
                "pre { background-color: #252525; padding: 12px; border-radius: 8px; overflow-x: auto; }" +
                "blockquote { border-left: 4px solid #80D8FF; padding-left: 12px; color: #AAAAAA; }" +
                "</style></head><body>" +
                convertMarkdownToHtml(content) +
                "</body></html>";

        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
    }

    private String convertMarkdownToHtml(String md) {
        if (md == null) return "";
        return md.replaceAll("(?m)^# (.*)$", "<h1>$1</h1>")
                .replaceAll("(?m)^## (.*)$", "<h2>$1</h2>")
                .replaceAll("(?m)^### (.*)$", "<h3>$1</h3>")
                .replaceAll("\\*\\*(.*?)\\*\\*", "<b>$1</b>")
                .replaceAll("\\*(.*?)\\*", "<i>$1</i>")
                .replaceAll("(?m)^> (.*)$", "<blockquote>$1</blockquote>")
                .replaceAll("`([^`]+)`", "<code>$1</code>")
                .replaceAll("\n", "<br>");
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }
}
