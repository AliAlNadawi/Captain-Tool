package io.captain.tools.ui.editor;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import io.captain.tools.R;
import io.captain.tools.core.security.EncryptionManager;
import io.captain.tools.core.system.TaskScheduler;
import io.captain.tools.ui.common.BaseActivity;
import io.captain.tools.util.ZLog;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

/**
 * شاشة تحليل الكود البرمجي (Smali/DEX) باستخدام الذكاء الاصطناعي (Gemini AI).
 * مع حفظ المفتاح مشفراً عبر EncryptionManager (Tink AES256-GCM + Android Keystore).
 */
public class AIAnalysisActivity extends BaseActivity {

    private static final String TAG = "AIAnalysisActivity";
    private static final String PREF_NAME = "ai_settings";
    private static final String KEY_GEMINI_API_ENCRYPTED = "gemini_api_key_encrypted";
    private static final String KEY_GEMINI_API_LEGACY = "gemini_api_key";

    // Primary modern fast endpoint and model
    private static final String GEMINI_API_BASE = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String PRIMARY_MODEL = "gemini-1.5-flash";
    private static final String FALLBACK_MODEL = "gemini-2.0-flash";

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    // Reusable single OkHttpClient instance with 60s timeout
    private static final OkHttpClient HTTP_CLIENT = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build();

    private String smaliCode;
    private TextView tvAnalysisResult;
    private MaterialButton btnStartAnalysis;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ai_analysis);

        // Fix status bar / navigation bar overlap
        View rootLayout = findViewById(R.id.rootLayout);
        if (rootLayout != null) {
            ViewCompat.setOnApplyWindowInsetsListener(rootLayout, (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return insets;
            });
        }

        smaliCode = getIntent().getStringExtra("smali_code");
        if (smaliCode == null) {
            smaliCode = "";
        }

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        tvAnalysisResult = findViewById(R.id.tvAnalysisResult);
        btnStartAnalysis = findViewById(R.id.btnStartAnalysis);

        if (btnStartAnalysis != null) {
            btnStartAnalysis.setOnClickListener(v -> startAnalysis());
        }

        if (smaliCode.trim().isEmpty()) {
            tvAnalysisResult.setText("لم يتم تمرير أي كود لتحليله.\nيمكنك فتح كود Smali من المحرر واختيار التحليل الذكي.");
        } else {
            tvAnalysisResult.setText("الكود جاهز للتحليل بواسطة Gemini AI:\n\n" + smaliCode);
        }

        if (getApiKey().isEmpty()) {
            showApiKeyDialog();
        }
    }

    /**
     * استرجاع مفتاح الـ API وفك تشفيره بأمان عبر EncryptionManager.
     */
    private String getApiKey() {
        android.content.SharedPreferences prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);

        // 1. فحص المفتاح المشفر أولاً
        String encrypted = prefs.getString(KEY_GEMINI_API_ENCRYPTED, "");
        if (!encrypted.isEmpty()) {
            try {
                return EncryptionManager.Companion.getInstance(this).decrypt(encrypted);
            } catch (Exception e) {
                ZLog.e("Failed to decrypt stored Gemini API key", e);
            }
        }

        // 2. الهجرة التلقائية في حال وجود مفتاح قديم غير مشفر
        String legacy = prefs.getString(KEY_GEMINI_API_LEGACY, "");
        if (!legacy.isEmpty()) {
            try {
                saveApiKey(legacy);
                prefs.edit().remove(KEY_GEMINI_API_LEGACY).apply();
                ZLog.i("Successfully migrated legacy Gemini API key to encrypted storage.");
                return legacy;
            } catch (Exception e) {
                ZLog.e("Failed to migrate legacy Gemini API key", e);
            }
        }

        return "";
    }

    /**
     * تشفير مفتاح الـ API وحفظه داخل SharedPreferences.
     */
    private void saveApiKey(String key) {
        android.content.SharedPreferences prefs = getSharedPreferences(PREF_NAME, MODE_PRIVATE);
        if (key == null || key.trim().isEmpty()) {
            prefs.edit()
                    .remove(KEY_GEMINI_API_ENCRYPTED)
                    .remove(KEY_GEMINI_API_LEGACY)
                    .apply();
            return;
        }

        try {
            String encrypted = EncryptionManager.Companion.getInstance(this).encrypt(key.trim());
            prefs.edit()
                    .putString(KEY_GEMINI_API_ENCRYPTED, encrypted)
                    .remove(KEY_GEMINI_API_LEGACY)
                    .apply();
            ZLog.d("Gemini API key encrypted and saved securely.");
        } catch (Exception e) {
            ZLog.e("Failed to encrypt Gemini API key", e);
            Toast.makeText(this, "حدث خطأ أثناء تشفير المفتاح", Toast.LENGTH_SHORT).show();
        }
    }

    private void showApiKeyDialog() {
        FrameLayout container = new FrameLayout(this);
        EditText input = new EditText(this);
        input.setHint("أدخل مفتاح Gemini API Key");
        input.setText(getApiKey());
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(padding, padding, padding, padding);
        container.addView(input);

        new AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle("إعدادات مفتاح Gemini AI")
                .setMessage("يتم تشفير وتأمين المفتاح محلياً باستخدام Google Tink و Keystore العتادي.")
                .setView(container)
                .setPositiveButton("حفظ", (d, w) -> {
                    String key = input.getText().toString().trim();
                    saveApiKey(key);
                    Toast.makeText(this, "تم حفظ وتشفير المفتاح بنجاح", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void startAnalysis() {
        String apiKey = getApiKey();
        if (apiKey.isEmpty()) {
            showApiKeyDialog();
            return;
        }

        if (smaliCode.trim().isEmpty()) {
            Toast.makeText(this, "لا يوجد كود لتحليله", Toast.LENGTH_SHORT).show();
            return;
        }

        if (btnStartAnalysis != null) {
            btnStartAnalysis.setEnabled(false);
            btnStartAnalysis.setText("جاري التحليل عبر الذكاء الاصطناعي...");
        }

        tvAnalysisResult.setText("جاري إرسال الكود وتحليله بواسطة Gemini AI... يرجى الانتظار.");

        TaskScheduler.submit(new TaskScheduler.Task("AI Analysis", TaskScheduler.Priority.HIGH) {
            @Override
            public void onExecute() throws Exception {
                String prompt = "You are an expert Android Reverse Engineer. Analyze this Smali code and explain what it does in clear Arabic, including its potential purpose, security implications, and notable logic:\n\n" + smaliCode;
                String result = callGeminiWithFallback(prompt, apiKey);
                TaskScheduler.runOnMain(() -> {
                    tvAnalysisResult.setText(result);
                    if (btnStartAnalysis != null) {
                        btnStartAnalysis.setEnabled(true);
                        btnStartAnalysis.setText(R.string.start_ai_analysis);
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                ZLog.e("AIAnalysis failed", e);
                TaskScheduler.runOnMain(() -> {
                    tvAnalysisResult.setText("خطأ أثناء الاتصال بالخدمة:\n" + e.getMessage() + "\n\nتأكد من صحة مفتاح Gemini API ومن اتصال الإنترنت.");
                    if (btnStartAnalysis != null) {
                        btnStartAnalysis.setEnabled(true);
                        btnStartAnalysis.setText(R.string.start_ai_analysis);
                    }
                });
            }
        });
    }

    /**
     * إرسال الطلب مع دعم التبديل التلقائي إلى نموذج احتياطي في حال عدم توفر النموذج الأساسي.
     */
    private String callGeminiWithFallback(String prompt, String apiKey) throws Exception {
        try {
            return requestGemini(PRIMARY_MODEL, prompt, apiKey);
        } catch (Exception primaryEx) {
            ZLog.w("Primary model " + PRIMARY_MODEL + " failed: " + primaryEx.getMessage() + ". Retrying with fallback: " + FALLBACK_MODEL);
            try {
                return requestGemini(FALLBACK_MODEL, prompt, apiKey);
            } catch (Exception fallbackEx) {
                throw new Exception("فشل التحليل بالنموذجين (" + primaryEx.getMessage() + " / " + fallbackEx.getMessage() + ")", primaryEx);
            }
        }
    }

    private String requestGemini(String modelName, String prompt, String apiKey) throws Exception {
        JSONObject json = new JSONObject();
        JSONArray contents = new JSONArray();
        JSONObject parts = new JSONObject();
        parts.put("text", prompt);

        JSONArray partsArray = new JSONArray();
        partsArray.put(parts);

        JSONObject content = new JSONObject();
        content.put("parts", partsArray);
        contents.put(content);
        json.put("contents", contents);

        RequestBody body = RequestBody.create(json.toString(), JSON);
        String endpoint = GEMINI_API_BASE + modelName + ":generateContent?key=" + apiKey;

        Request request = new Request.Builder()
                .url(endpoint)
                .post(body)
                .build();

        try (Response response = HTTP_CLIENT.newCall(request).execute()) {
            String responseBody = response.body() != null ? response.body().string() : "";
            if (!response.isSuccessful()) {
                ZLog.e("Gemini API Error (" + response.code() + "): " + responseBody);
                throw new Exception("API Error (" + response.code() + "): " + responseBody);
            }

            JSONObject responseJson = new JSONObject(responseBody);
            JSONArray candidates = responseJson.optJSONArray("candidates");
            if (candidates == null || candidates.length() == 0) {
                throw new Exception("لم يتم استلام أي إجابة من النموذج");
            }

            JSONObject firstCandidate = candidates.getJSONObject(0);
            JSONObject candidateContent = firstCandidate.getJSONObject("content");
            JSONArray responseParts = candidateContent.getJSONArray("parts");
            return responseParts.getJSONObject(0).getString("text");
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_ai_analysis, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            finish();
            return true;
        } else if (id == R.id.action_settings) {
            showApiKeyDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
