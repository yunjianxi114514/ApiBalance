package com.apibalance.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.Base64;
import android.util.TypedValue;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.InvalidAlgorithmParameterException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.UnrecoverableKeyException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.SSLException;

public final class MainActivity extends Activity {
    private static final String STATE_PREFS = "balance_state";
    private static final String PREF_CACHE = "cache_payload";
    private static final String PREF_CACHE_SALT = "cache_salt";
    private static final String PREF_TIME = "cache_time";
    private static final String PREF_KEY_ID = "cache_key_id";
    private static final String SECURE_PREFS = "secure_credentials";
    private static final String SECURE_ENTRY = "api_key";
    private static final String KEY_ALIAS = "apibalance_api_key_v1";
    private static final long AUTO_REFRESH_MS = 5 * 60 * 1000L;
    private static final int MAX_RESPONSE_BYTES = 128 * 1024;
    private static final int MAX_AMOUNT_DIGITS = 24;
    private static final int MAX_AMOUNT_FRACTION_DIGITS = 12;
    private static final int MAX_BALANCE_ENTRIES = 32;
    private static final int CACHE_SALT_BYTES = 16;
    private static final Pattern AMOUNT_PATTERN = Pattern.compile(
            "\\d{1," + MAX_AMOUNT_DIGITS + "}(?:\\.\\d{1," + MAX_AMOUNT_FRACTION_DIGITS + "})?");
    private static final Pattern CURRENCY_PATTERN = Pattern.compile("[A-Z]{2,8}");
    private static final String KEY_PAGE = "https://platform.deepseek.com/api_keys";

    private android.widget.ScrollView scrollView;
    private EditText etKey;
    private TextView tvAmount;
    private TextView tvDetail;
    private TextView tvStatus;
    private TextView tvUpdated;
    private Button btnRefresh;
    private Button btnSave;
    private Button btnGetKey;
    private Button btnClear;
    private SharedPreferences prefs;
    private ExecutorService io;
    private Handler ui;

    private String savedKey;
    private String currentPayload;
    private long lastUpdated;
    private long lastAttemptAt;
    private boolean loading;

    /** Small holder so focus can scroll the key form into view. */
    private View keyContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        configureWindow();
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(STATE_PREFS, MODE_PRIVATE);
        io = Executors.newSingleThreadExecutor();
        ui = new Handler(Looper.getMainLooper());

        etKey = findViewById(R.id.etKey);
        scrollView = findViewById(R.id.scrollView);
        tvAmount = findViewById(R.id.tvAmount);
        tvDetail = findViewById(R.id.tvDetail);
        tvStatus = findViewById(R.id.tvStatus);
        tvUpdated = findViewById(R.id.tvUpdated);
        btnRefresh = findViewById(R.id.btnRefresh);
        btnSave = findViewById(R.id.btnSave);
        btnGetKey = findViewById(R.id.btnGetKey);
        btnClear = findViewById(R.id.btnClear);
        keyContainer = findViewById(R.id.keyCard);

        savedKey = loadSecret();
        if (savedKey != null) {
            etKey.setText(savedKey);
            etKey.setSelection(savedKey.length());
            if (!restoreCache(savedKey)) {
                resetDisplay();
            }
        } else {
            resetDisplay();
        }
        updateKeyUi();
        setBusy(false);
        setupListeners();
    }

    private void configureWindow() {
        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(getColor(R.color.primary_dark));
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            window.setNavigationBarColor(getColor(R.color.page_bg));
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        } else {
            window.setNavigationBarColor(getColor(R.color.primary_dark));
        }
    }

    private void setupListeners() {
        btnRefresh.setOnClickListener(v -> onRefreshClicked());
        btnSave.setOnClickListener(v -> saveAndQuery());
        btnGetKey.setOnClickListener(v -> openKeyPage());
        btnClear.setOnClickListener(v -> confirmClear());
        etKey.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveAndQuery();
                return true;
            }
            return false;
        });
        etKey.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                v.postDelayed(() -> {
                    if (keyContainer != null) {
                        scrollView.smoothScrollTo(0, Math.max(0, keyContainer.getTop() - 16));
                    }
                }, 250);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (savedKey != null && !loading && savedKey.equals(normalize(etKey.getText().toString()))
                && System.currentTimeMillis() - lastAttemptAt > AUTO_REFRESH_MS) {
            startQuery(savedKey);
        }
    }

    private void updateKeyUi() {
        btnClear.setVisibility(savedKey == null ? View.GONE : View.VISIBLE);
    }

    private void onRefreshClicked() {
        if (loading) {
            return;
        }
        String typed = normalize(etKey.getText().toString());
        if (savedKey == null) {
            showMessage("请先填写 API 密钥并点击「保存并查询」。", true);
            etKey.requestFocus();
            return;
        }
        if (!typed.equals(savedKey)) {
            showMessage("密钥有修改，请先点击「保存并查询」。", true);
            etKey.requestFocus();
            return;
        }
        startQuery(savedKey);
    }

    private void saveAndQuery() {
        if (loading) {
            return;
        }
        String key = normalize(etKey.getText().toString());
        String problem = validateKey(key);
        if (problem != null) {
            showMessage(problem, true);
            etKey.requestFocus();
            return;
        }
        if (!saveSecret(key)) {
            showMessage("无法安全保存密钥（系统密钥库不可用），请重试。", true);
            return;
        }
        boolean changed = !key.equals(savedKey);
        savedKey = key;
        if (changed) {
            clearCacheState();
            resetDisplay();
        }
        hideKeyboard();
        etKey.clearFocus();
        updateKeyUi();
        startQuery(key);
    }

    private void startQuery(final String key) {
        if (loading || key == null) {
            return;
        }
        loading = true;
        lastAttemptAt = System.currentTimeMillis();
        setBusy(true);
        showMessage("正在查询…", false);

        io.execute(() -> {
            try {
                final ApiResponse response = fetchBalance(key);
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    loading = false;
                    setBusy(false);
                    if (!key.equals(savedKey)) {
                        return;
                    }
                    long now = System.currentTimeMillis();
                    renderBalance(response.balance);
                    tvUpdated.setText("更新于 " + formatTime(now));
                    currentPayload = response.payload;
                    lastUpdated = now;
                    try {
                        String salt = randomSalt();
                        String encryptedPayload = encryptForStorage(response.payload);
                        prefs.edit()
                                .putString(PREF_CACHE, encryptedPayload)
                                .putLong(PREF_TIME, now)
                                .putString(PREF_CACHE_SALT, salt)
                                .putString(PREF_KEY_ID, keyId(key, salt))
                                .apply();
                    } catch (Exception ignored) {
                        // The live result has already rendered; skip caching if storage is unavailable.
                        clearCachePrefs();
                    }
                });
            } catch (final ApiException e) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    loading = false;
                    setBusy(false);
                    if (key.equals(savedKey)) {
                        showQueryFailure(e.getMessage());
                    }
                });
            } catch (Throwable ignored) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    loading = false;
                    setBusy(false);
                    if (key.equals(savedKey)) {
                        showQueryFailure("查询失败，请稍后重试。");
                    }
                });
            }
        });
    }

    private void setBusy(boolean busy) {
        btnRefresh.setEnabled(!busy);
        btnSave.setEnabled(!busy);
        btnGetKey.setEnabled(!busy);
        etKey.setEnabled(!busy);
        btnClear.setEnabled(!busy);
        btnRefresh.setText(busy ? "查询中…" : "刷新余额");
        btnRefresh.setAlpha(busy ? 0.65f : 1f);
        btnSave.setAlpha(busy ? 0.55f : 1f);
        btnClear.setAlpha(busy || savedKey == null ? 0.4f : 1f);
    }

    private void showMessage(String message, boolean error) {
        tvDetail.setText(message);
        tvDetail.setTextColor(getColor(error ? R.color.danger : R.color.text_secondary));
    }

    private void showQueryFailure(String message) {
        if (currentPayload == null) {
            showMessage(message, true);
            return;
        }
        showMessage(message + " 已保留上次查询结果。", true);
        tvStatus.setText("上次结果");
        tvStatus.setBackgroundResource(R.drawable.bg_pill_idle);
        tvStatus.setTextColor(getColor(R.color.idle_text));
    }

    private void resetDisplay() {
        currentPayload = null;
        lastUpdated = 0;
        tvAmount.setText("¥ --");
        tvAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        tvDetail.setText("保存 API 密钥后即可查询余额");
        tvDetail.setTextColor(getColor(R.color.text_secondary));
        tvStatus.setText("未查询");
        tvStatus.setBackgroundResource(R.drawable.bg_pill_idle);
        tvStatus.setTextColor(getColor(R.color.idle_text));
        tvUpdated.setText("尚未查询");
    }

    private boolean restoreCache(String key) {
        try {
            String salt = prefs.getString(PREF_CACHE_SALT, null);
            if (salt == null) {
                // 1.0.0 stored the payload in plaintext; discard that legacy cache on upgrade.
                clearCacheState();
                return false;
            }
            if (!keyId(key, salt).equals(prefs.getString(PREF_KEY_ID, null))) {
                return false;
            }
            String encryptedPayload = prefs.getString(PREF_CACHE, null);
            long time = prefs.getLong(PREF_TIME, 0L);
            if (encryptedPayload == null || time <= 0L) {
                return false;
            }
            String payload = decryptForStorage(encryptedPayload);
            BalanceData data = parseBalance(payload);
            currentPayload = payload;
            lastUpdated = time;
            renderBalance(data);
            tvUpdated.setText("更新于 " + formatTime(time));
            return true;
        } catch (Exception e) {
            // A malformed, tampered, or incompatible cache must never block startup.
            clearCacheState();
            return false;
        }
    }

    private void clearCachePrefs() {
        prefs.edit().remove(PREF_CACHE).remove(PREF_TIME).remove(PREF_KEY_ID).remove(PREF_CACHE_SALT).apply();
    }

    private void clearCacheState() {
        clearCachePrefs();
        currentPayload = null;
        lastUpdated = 0;
    }

    private void renderBalance(BalanceData data) {
        BalanceEntry primary = null;
        for (BalanceEntry entry : data.balances) {
            if ("CNY".equals(entry.currency)) {
                primary = entry;
                break;
            }
        }
        if (primary == null && !data.balances.isEmpty()) {
            primary = data.balances.get(0);
        }

        if (primary == null) {
            tvAmount.setText("暂无余额明细");
            tvAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        } else {
            renderAmount(primary);
        }

        StringBuilder detail = new StringBuilder();
        if (primary == null) {
            detail.append("接口没有返回余额明细。");
        } else {
            detail.append("充值 ").append(money(primary.currency, primary.toppedUp))
                    .append("   ·   赠送 ").append(money(primary.currency, primary.granted));
            for (BalanceEntry entry : data.balances) {
                if (entry != primary) {
                    detail.append('\n').append("另有 ").append(money(entry.currency, entry.total))
                            .append("（充值 ").append(money(entry.currency, entry.toppedUp))
                            .append("，赠送 ").append(money(entry.currency, entry.granted)).append("）");
                }
            }
        }
        tvDetail.setText(detail.toString());
        tvDetail.setTextColor(getColor(R.color.text_secondary));

        if (data.available) {
            tvStatus.setText("可调用");
            tvStatus.setBackgroundResource(R.drawable.bg_pill_ok);
            tvStatus.setTextColor(getColor(R.color.ok_text));
        } else {
            tvStatus.setText("余额不足");
            tvStatus.setBackgroundResource(R.drawable.bg_pill_low);
            tvStatus.setTextColor(getColor(R.color.low_text));
        }
    }

    private void renderAmount(BalanceEntry entry) {
        String prefix = symbolPrefix(entry.currency);
        String full = prefix + formatAmount(entry.total);
        float size = 40f;
        if (full.length() > 18) {
            size = 24f;
        } else if (full.length() > 15) {
            size = 28f;
        } else if (full.length() > 12) {
            size = 32f;
        }
        tvAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        SpannableString styled = new SpannableString(full);
        styled.setSpan(new RelativeSizeSpan(0.62f), 0, prefix.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        styled.setSpan(new ForegroundColorSpan(getColor(R.color.text_secondary)), 0, prefix.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tvAmount.setText(styled);
    }

    private void confirmClear() {
        if (loading) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("清除本机密钥？")
                .setMessage("API 密钥和余额缓存会从本机删除。你在 DeepSeek 平台创建的密钥仍然有效。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清除", (dialog, which) -> {
                    clearSecret();
                    savedKey = null;
                    clearCacheState();
                    lastAttemptAt = 0L;
                    resetDisplay();
                    etKey.setText("");
                    etKey.clearFocus();
                    hideKeyboard();
                    updateKeyUi();
                    setBusy(false);
                })
                .show();
    }

    private void openKeyPage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(KEY_PAGE)));
        } catch (Exception e) {
            showMessage("无法打开浏览器，请手动访问 platform.deepseek.com 获取 API 密钥。", true);
        }
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etKey.getWindowToken(), 0);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static String validateKey(String key) {
        if (key.isEmpty()) {
            return "请输入 API 密钥。";
        }
        if (key.length() < 8 || key.length() > 512) {
            return "API 密钥长度应为 8–512 个字符。";
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < 33 || c > 126) {
                return "API 密钥只能包含可见英文字符，请检查空格或换行。";
            }
        }
        return null;
    }

    private static String randomSalt() {
        byte[] salt = new byte[CACHE_SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        return Base64.encodeToString(salt, Base64.NO_WRAP);
    }

    private static String keyId(String key, String salt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(Base64.decode(salt, Base64.NO_WRAP));
            byte[] bytes = digest.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                out.append(String.format(Locale.US, "%02x", b & 0xff));
            }
            return out.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static String formatTime(long at) {
        return new SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA).format(new Date(at));
    }

    private static String formatAmount(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.scale() < 0
                || value.scale() > MAX_AMOUNT_FRACTION_DIGITS
                || value.precision() > MAX_AMOUNT_DIGITS + MAX_AMOUNT_FRACTION_DIGITS) {
            return "—";
        }
        try {
            return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
        } catch (ArithmeticException e) {
            return "—";
        }
    }

    private static String symbolPrefix(String currency) {
        if ("CNY".equals(currency)) {
            return "¥ ";
        }
        if ("USD".equals(currency)) {
            return "$ ";
        }
        return currency + " ";
    }

    private static String money(String currency, BigDecimal value) {
        return symbolPrefix(currency) + formatAmount(value);
    }

    // ---------------------------------------------------------------------
    // API access
    // ---------------------------------------------------------------------

    private static final class ApiResponse {
        final BalanceData balance;
        final String payload;

        ApiResponse(BalanceData balance, String payload) {
            this.balance = balance;
            this.payload = payload;
        }
    }

    private static final class ApiException extends Exception {
        ApiException(String message) {
            super(message);
        }
    }

    private static final class BalanceEntry {
        final String currency;
        final BigDecimal total;
        final BigDecimal granted;
        final BigDecimal toppedUp;

        BalanceEntry(String currency, BigDecimal total, BigDecimal granted, BigDecimal toppedUp) {
            this.currency = currency;
            this.total = total;
            this.granted = granted;
            this.toppedUp = toppedUp;
        }
    }

    private static final class BalanceData {
        final boolean available;
        final List<BalanceEntry> balances;

        BalanceData(boolean available, List<BalanceEntry> balances) {
            this.available = available;
            this.balances = balances;
        }
    }

    private static ApiResponse fetchBalance(String apiKey) throws ApiException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(BuildConfig.BALANCE_API_URL).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Authorization", "Bearer " + apiKey);
            connection.setRequestProperty("User-Agent", "ApiBalance/1.0");

            int code = connection.getResponseCode();
            if (code == 200) {
                String payload = readBody(connection.getInputStream());
                try {
                    BalanceData balance = parseBalance(payload);
                    return new ApiResponse(balance, payload);
                } catch (JSONException e) {
                    throw new ApiException("服务返回的数据无法识别，请稍后重试。");
                }
            }

            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                throw new ApiException("接口返回了重定向，已拒绝继续请求。");
            }
            switch (code) {
                case 401:
                    throw new ApiException("API 密钥无效或已失效，请检查后重试。");
                case 402:
                    throw new ApiException("账户余额不足，暂时无法调用 API。");
                case 403:
                    throw new ApiException("无权查询余额，请确认密钥所属账户。");
                case 404:
                    throw new ApiException("余额接口不存在，请稍后重试。");
                case 429:
                    throw new ApiException("请求过于频繁，请稍后再试。");
                default:
                    if (code >= 500) {
                        throw new ApiException("DeepSeek 服务暂时不可用，请稍后再试。");
                    }
                    throw new ApiException("查询失败（HTTP " + code + "）。");
            }
        } catch (ApiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new ApiException("请求超时，请检查网络后重试。");
        } catch (UnknownHostException e) {
            throw new ApiException("无法连接网络，请检查网络后重试。");
        } catch (SSLException e) {
            throw new ApiException("安全连接失败，请检查网络或系统时间。");
        } catch (IOException e) {
            throw new ApiException("网络请求失败，请检查网络后重试。");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readBody(InputStream input) throws IOException, ApiException {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (out.size() + read > MAX_RESPONSE_BYTES) {
                    throw new ApiException("接口返回内容过大，已停止读取。");
                }
                out.write(buffer, 0, read);
            }
            return out.toString("UTF-8");
        }
    }

    private static BalanceData parseBalance(String payload) throws JSONException {
        JSONObject root = new JSONObject(payload);
        Object availableValue = root.opt("is_available");
        Object infosValue = root.opt("balance_infos");
        if (!(availableValue instanceof Boolean) || !(infosValue instanceof JSONArray)) {
            throw new JSONException("Missing balance fields");
        }

        JSONArray infos = (JSONArray) infosValue;
        if (infos.length() > MAX_BALANCE_ENTRIES) {
            throw new JSONException("Too many balance entries");
        }
        List<BalanceEntry> entries = new ArrayList<>();
        for (int i = 0; i < infos.length(); i++) {
            JSONObject info = infos.getJSONObject(i);
            String currency = info.getString("currency").trim().toUpperCase(Locale.ROOT);
            if (!CURRENCY_PATTERN.matcher(currency).matches()) {
                throw new JSONException("Invalid currency");
            }
            entries.add(new BalanceEntry(
                    currency,
                    parseMoney(info.getString("total_balance")),
                    parseMoney(info.optString("granted_balance", "0")),
                    parseMoney(info.optString("topped_up_balance", "0"))
            ));
        }
        return new BalanceData((Boolean) availableValue, entries);
    }

    private static BigDecimal parseMoney(String value) throws JSONException {
        if (value == null) {
            throw new JSONException("Missing amount");
        }
        String normalized = value.trim();
        if (!AMOUNT_PATTERN.matcher(normalized).matches()) {
            throw new JSONException("Invalid amount");
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            throw new JSONException("Invalid amount");
        }
    }

    // ---------------------------------------------------------------------
    // Local encrypted storage
    // ---------------------------------------------------------------------

    private SecretKey existingSecretKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            return null;
        }
        return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
    }

    private SecretKey getOrCreateSecretKey() throws Exception {
        SecretKey existing = existingSecretKey();
        if (existing != null) {
            return existing;
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build();
        generator.init(spec);
        return generator.generateKey();
    }

    private String encryptForStorage(String plaintext) throws Exception {
        SecretKey key = getOrCreateSecretKey();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        byte[] iv = cipher.getIV();
        byte[] blob = new byte[1 + iv.length + ciphertext.length];
        blob[0] = 1;
        System.arraycopy(iv, 0, blob, 1, iv.length);
        System.arraycopy(ciphertext, 0, blob, 1 + iv.length, ciphertext.length);
        return Base64.encodeToString(blob, Base64.NO_WRAP);
    }

    private String decryptForStorage(String encoded) throws Exception {
        byte[] blob = Base64.decode(encoded, Base64.NO_WRAP);
        if (blob.length < 1 + 12 + 16 || blob[0] != 1) {
            throw new IllegalStateException("Invalid stored secret");
        }
        SecretKey key = existingSecretKey();
        if (key == null) {
            throw new IllegalStateException("Missing key");
        }
        byte[] iv = Arrays.copyOfRange(blob, 1, 13);
        byte[] ciphertext = Arrays.copyOfRange(blob, 13, blob.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
    }

    private boolean saveSecret(String secret) {
        try {
            String encoded = encryptForStorage(secret);
            return getSharedPreferences(SECURE_PREFS, MODE_PRIVATE).edit()
                    .putString(SECURE_ENTRY, encoded).commit();
        } catch (Exception e) {
            return false;
        }
    }

    private String loadSecret() {
        SharedPreferences secure = getSharedPreferences(SECURE_PREFS, MODE_PRIVATE);
        String encoded = secure.getString(SECURE_ENTRY, null);
        if (encoded == null) {
            return null;
        }
        try {
            return decryptForStorage(encoded);
        } catch (KeyPermanentlyInvalidatedException | UnrecoverableKeyException e) {
            // The Keystore key cannot be recovered; remove the unusable alias/ciphertext.
            clearSecret();
            return null;
        } catch (IllegalArgumentException | IllegalStateException
                 | AEADBadTagException | InvalidAlgorithmParameterException e) {
            // Corrupt or incompatible ciphertext: discard it rather than retrying forever.
            secure.edit().remove(SECURE_ENTRY).commit();
            return null;
        } catch (Exception e) {
            // Likely a transient Keystore/provider failure: keep ciphertext for a later retry.
            return null;
        }
    }

    private void clearSecret() {
        getSharedPreferences(SECURE_PREFS, MODE_PRIVATE).edit().remove(SECURE_ENTRY).commit();
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS);
            }
        } catch (Exception ignored) {
            // Deleting the stored ciphertext above is enough to make the key unusable.
        }
    }

    @Override
    protected void onDestroy() {
        if (io != null) {
            io.shutdownNow();
        }
        if (ui != null) {
            ui.removeCallbacksAndMessages(null);
        }
        super.onDestroy();
    }
}
