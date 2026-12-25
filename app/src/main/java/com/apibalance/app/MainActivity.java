package com.apibalance.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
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
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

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
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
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
    private static final String USAGE_SECURE_ENTRY = "usage_token";
    private static final String KEY_ALIAS = "apibalance_api_key_v1";
    private static final String USAGE_KEY_ALIAS = "apibalance_usage_token_v1";
    private static final String SETTINGS_PREFS = "app_settings";
    private static final String PREF_LANGUAGE = "language";
    private static final String PREF_USAGE_RANGE = "usage_range";
    private static final long AUTO_REFRESH_MS = 5 * 60 * 1000L;
    private static final int MAX_RESPONSE_BYTES = 128 * 1024;
    private static final int MAX_AMOUNT_DIGITS = 24;
    private static final int MAX_AMOUNT_FRACTION_DIGITS = 12;
    private static final int MAX_BALANCE_ENTRIES = 32;
    private static final int MAX_USAGE_TOKEN_LENGTH = 8192;
    private static final int DEFAULT_USAGE_RANGE = 3;
    private static final int USAGE_PERIOD_COUNT = 6;
    private static final int CACHE_SALT_BYTES = 16;
    private static final Pattern AMOUNT_PATTERN = Pattern.compile(
            "\\d{1," + MAX_AMOUNT_DIGITS + "}(?:\\.\\d{1," + MAX_AMOUNT_FRACTION_DIGITS + "})?");
    private static final Pattern USAGE_AMOUNT_PATTERN = Pattern.compile(
            "-?\\d{1," + MAX_AMOUNT_DIGITS + "}(?:\\.\\d{1," + MAX_AMOUNT_FRACTION_DIGITS + "})?");
    private static final Pattern CURRENCY_PATTERN = Pattern.compile("[A-Z]{2,8}");
    private static final String KEY_PAGE = "https://platform.deepseek.com/api_keys";
    private static final String USAGE_PAGE = "https://platform.deepseek.com/usage";
    private static final String USAGE_AMOUNT_PATH = "/usage/by_api_key/amount";
    private static final String USAGE_COST_PATH = "/usage/by_api_key/cost";
    private static final String USAGE_SUMMARY_PATH = "/users/get_user_summary";
    private static final String TOKEN_HELPER_COMMAND =
            "JSON.parse(localStorage.getItem('userToken')).value";
    private static final long GMT8_OFFSET_SECONDS = 8L * 60L * 60L;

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
    private Button btnLanguage;
    private TextView tvUsageUpdated;
    private TextView tvUsageLifetime;
    private TextView tvUsageCost;
    private TextView tvUsageRequests;
    private TextView tvUsageTokens;
    private TextView tvUsageBreakdownTitle;
    private TextView tvUsageBreakdown;
    private TextView tvUsageStatus;
    private EditText etUsageToken;
    private Spinner spinnerUsagePeriod;
    private Button btnUsageRefresh;
    private Button btnUsageSave;
    private Button btnUsageDisconnect;
    private Button btnUsageOpen;
    private Button btnUsageHelp;
    private SharedPreferences prefs;
    private SharedPreferences settingsPrefs;
    private ExecutorService io;
    private Handler ui;

    private String savedKey;
    private String currentPayload;
    private long lastUpdated;
    private long lastAttemptAt;
    private boolean loading;
    private String savedUsageToken;
    private boolean usageLoading;
    private int usageRangeIndex = DEFAULT_USAGE_RANGE;
    private UsageData currentUsage;

    /** Small holder so focus can scroll the key form into view. */
    private View keyContainer;

    @Override
    protected void attachBaseContext(Context newBase) {
        SharedPreferences storedSettings = newBase.getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE);
        String language = storedSettings.getString(PREF_LANGUAGE, null);
        if (language == null) {
            language = "zh".equalsIgnoreCase(newBase.getResources().getConfiguration().locale.getLanguage())
                    ? "zh" : "en";
        }
        Locale locale = new Locale(language);
        Locale.setDefault(locale);
        Configuration configuration = new Configuration(newBase.getResources().getConfiguration());
        configuration.setLocale(locale);
        super.attachBaseContext(newBase.createConfigurationContext(configuration));
    }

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
        btnLanguage = findViewById(R.id.btnLanguage);
        keyContainer = findViewById(R.id.keyCard);
        tvUsageUpdated = findViewById(R.id.tvUsageUpdated);
        tvUsageLifetime = findViewById(R.id.tvUsageLifetime);
        tvUsageCost = findViewById(R.id.tvUsageCost);
        tvUsageRequests = findViewById(R.id.tvUsageRequests);
        tvUsageTokens = findViewById(R.id.tvUsageTokens);
        tvUsageBreakdownTitle = findViewById(R.id.tvUsageBreakdownTitle);
        tvUsageBreakdown = findViewById(R.id.tvUsageBreakdown);
        tvUsageStatus = findViewById(R.id.tvUsageStatus);
        etUsageToken = findViewById(R.id.etUsageToken);
        spinnerUsagePeriod = findViewById(R.id.spinnerUsagePeriod);
        btnUsageRefresh = findViewById(R.id.btnUsageRefresh);
        btnUsageSave = findViewById(R.id.btnUsageSave);
        btnUsageDisconnect = findViewById(R.id.btnUsageDisconnect);
        btnUsageOpen = findViewById(R.id.btnUsageOpen);
        btnUsageHelp = findViewById(R.id.btnUsageHelp);
        settingsPrefs = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE);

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
        usageRangeIndex = Math.max(0, Math.min(USAGE_PERIOD_COUNT - 1,
                settingsPrefs.getInt(PREF_USAGE_RANGE, DEFAULT_USAGE_RANGE)));
        ArrayAdapter<String> periodAdapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item,
                getResources().getStringArray(R.array.usage_periods));
        periodAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerUsagePeriod.setAdapter(periodAdapter);
        spinnerUsagePeriod.setSelection(usageRangeIndex, false);
        savedUsageToken = loadUsageToken();
        if (savedUsageToken != null) {
            etUsageToken.setText(savedUsageToken);
            etUsageToken.setSelection(savedUsageToken.length());
        }
        updateKeyUi();
        updateUsageUi();
        setBusy(false);
        setupListeners();
        if (savedUsageToken != null) {
            loadUsage();
        }
        if (savedInstanceState != null) {
            scrollView.post(() -> scrollView.scrollTo(0, 0));
        }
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
        btnLanguage.setOnClickListener(v -> toggleLanguage());
        btnUsageRefresh.setOnClickListener(v -> loadUsage());
        btnUsageSave.setOnClickListener(v -> saveUsageTokenAndQuery());
        btnUsageDisconnect.setOnClickListener(v -> confirmDisconnectUsage());
        btnUsageOpen.setOnClickListener(v -> openUsagePage());
        btnUsageHelp.setOnClickListener(v -> showUsageHelp());
        spinnerUsagePeriod.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view, int position, long id) {
                if (position == usageRangeIndex) {
                    return;
                }
                usageRangeIndex = position;
                settingsPrefs.edit().putInt(PREF_USAGE_RANGE, usageRangeIndex).apply();
                if (savedUsageToken != null) {
                    loadUsage();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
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
        etUsageToken.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveUsageTokenAndQuery();
                return true;
            }
            return false;
        });
    }

    private boolean isEnglish() {
        return "en".equalsIgnoreCase(getResources().getConfiguration().locale.getLanguage());
    }

    private void toggleLanguage() {
        settingsPrefs.edit().putString(PREF_LANGUAGE, isEnglish() ? "zh" : "en").apply();
        btnLanguage.clearFocus();
        scrollView.scrollTo(0, 0);
        recreate();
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
            showMessage(getString(R.string.err_refresh_without_key), true);
            etKey.requestFocus();
            return;
        }
        if (!typed.equals(savedKey)) {
            showMessage(getString(R.string.err_key_modified), true);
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
            showMessage(getString(R.string.err_key_not_saved), true);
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
        showMessage(getString(R.string.refreshing), false);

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
                    tvUpdated.setText(getString(R.string.updated_at, formatTime(now)));
                    currentPayload = response.payload;
                    lastUpdated = now;
                    try {
                        String salt = randomSalt();
                        String encryptedPayload = encryptForStorage(KEY_ALIAS, response.payload);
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
                        showQueryFailure(getString(R.string.err_generic_query));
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
        btnRefresh.setText(busy ? R.string.refreshing : R.string.refresh_balance);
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
        showMessage(message + " " + getString(R.string.keep_previous_result), true);
        tvStatus.setText(R.string.status_stale);
        tvStatus.setBackgroundResource(R.drawable.bg_pill_idle);
        tvStatus.setTextColor(getColor(R.color.idle_text));
    }

    private void resetDisplay() {
        currentPayload = null;
        lastUpdated = 0;
        tvAmount.setText(R.string.amount_placeholder);
        tvAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        tvDetail.setText(R.string.balance_intro);
        tvDetail.setTextColor(getColor(R.color.text_secondary));
        tvStatus.setText(R.string.status_unqueried);
        tvStatus.setBackgroundResource(R.drawable.bg_pill_idle);
        tvStatus.setTextColor(getColor(R.color.idle_text));
        tvUpdated.setText(R.string.not_checked);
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
            String payload = decryptForStorage(KEY_ALIAS, encryptedPayload);
            BalanceData data = parseBalance(payload);
            currentPayload = payload;
            lastUpdated = time;
            renderBalance(data);
            tvUpdated.setText(getString(R.string.updated_at, formatTime(time)));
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
            tvAmount.setText(R.string.balance_no_entries);
            tvAmount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        } else {
            renderAmount(primary);
        }

        StringBuilder detail = new StringBuilder();
        if (primary == null) {
            detail.append(getString(R.string.balance_detail_no_entries));
        } else {
            String topped = getString(R.string.balance_topped, money(primary.currency, primary.toppedUp));
            String granted = getString(R.string.balance_granted, money(primary.currency, primary.granted));
            detail.append(getString(R.string.balance_pair, topped, granted));
            for (BalanceEntry entry : data.balances) {
                if (entry != primary) {
                    detail.append('\n').append(getString(
                            R.string.balance_other,
                            money(entry.currency, entry.total),
                            money(entry.currency, entry.toppedUp),
                            money(entry.currency, entry.granted)));
                }
            }
        }
        tvDetail.setText(detail.toString());
        tvDetail.setTextColor(getColor(R.color.text_secondary));

        if (data.available) {
            tvStatus.setText(R.string.status_available);
            tvStatus.setBackgroundResource(R.drawable.bg_pill_ok);
            tvStatus.setTextColor(getColor(R.color.ok_text));
        } else {
            tvStatus.setText(R.string.status_insufficient);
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
                .setTitle(R.string.dialog_clear_title)
                .setMessage(R.string.dialog_clear_message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.dialog_clear, (dialog, which) -> {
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
            showMessage(getString(R.string.err_open_key_page), true);
        }
    }

    private void updateUsageUi() {
        boolean hasToken = savedUsageToken != null;
        btnUsageDisconnect.setVisibility(hasToken ? View.VISIBLE : View.GONE);
        btnUsageDisconnect.setEnabled(hasToken && !usageLoading);
        btnUsageRefresh.setEnabled(hasToken && !usageLoading);
        btnUsageSave.setEnabled(!usageLoading);
        spinnerUsagePeriod.setEnabled(hasToken && !usageLoading);
        btnUsageRefresh.setText(usageLoading ? R.string.usage_loading : R.string.usage_refresh);
        if (!hasToken) {
            currentUsage = null;
            tvUsageUpdated.setText(R.string.usage_not_connected_short);
            tvUsageLifetime.setVisibility(View.GONE);
            tvUsageCost.setText("--");
            tvUsageRequests.setText("--");
            tvUsageTokens.setText("--");
            tvUsageBreakdownTitle.setVisibility(View.GONE);
            tvUsageBreakdown.setVisibility(View.GONE);
            showUsageStatus(getString(R.string.usage_not_connected), false);
        }
    }

    private void showUsageStatus(String message, boolean error) {
        tvUsageStatus.setVisibility(View.VISIBLE);
        tvUsageStatus.setText(message);
        tvUsageStatus.setTextColor(getColor(error ? R.color.danger : R.color.text_secondary));
    }

    private String validateUsageToken(String token) {
        if (token.isEmpty()) {
            return getString(R.string.usage_token_empty);
        }
        if (token.length() < 16 || token.length() > MAX_USAGE_TOKEN_LENGTH) {
            return getString(R.string.usage_token_length);
        }
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (c < 33 || c > 126) {
                return getString(R.string.usage_token_chars);
            }
        }
        return null;
    }

    private void saveUsageTokenAndQuery() {
        if (usageLoading) {
            return;
        }
        String token = normalize(etUsageToken.getText().toString());
        String problem = validateUsageToken(token);
        if (problem != null) {
            showUsageStatus(problem, true);
            etUsageToken.requestFocus();
            return;
        }
        if (!saveUsageToken(token)) {
            showUsageStatus(getString(R.string.usage_token_save_failed), true);
            return;
        }
        savedUsageToken = token;
        hideKeyboardFrom(etUsageToken);
        etUsageToken.clearFocus();
        updateUsageUi();
        loadUsage();
    }

    private void loadUsage() {
        if (usageLoading) {
            return;
        }
        final String token = savedUsageToken;
        if (token == null) {
            updateUsageUi();
            return;
        }
        usageLoading = true;
        updateUsageUi();
        showUsageStatus(getString(R.string.usage_loading), false);
        final int rangeIndex = usageRangeIndex;
        io.execute(() -> {
            try {
                final UsageData data = fetchUsage(token, rangeIndex);
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    usageLoading = false;
                    if (!token.equals(savedUsageToken)) {
                        updateUsageUi();
                        return;
                    }
                    renderUsage(data);
                    tvUsageUpdated.setText(getString(R.string.updated_at, formatTime(System.currentTimeMillis())));
                    tvUsageStatus.setVisibility(View.GONE);
                    updateUsageUi();
                });
            } catch (final ApiException e) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    usageLoading = false;
                    updateUsageUi();
                    if (token.equals(savedUsageToken)) {
                        showUsageStatus(e.getMessage(), true);
                    }
                });
            } catch (Throwable ignored) {
                ui.post(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    usageLoading = false;
                    updateUsageUi();
                    if (token.equals(savedUsageToken)) {
                        showUsageStatus(getString(R.string.usage_err_generic), true);
                    }
                });
            }
        });
    }

    private void renderUsage(UsageData data) {
        currentUsage = data;
        tvUsageCost.setText(formatUsageMoney(data.currency, data.cost));
        tvUsageRequests.setText(String.format(Locale.US, "%,d", data.requests));
        tvUsageTokens.setText(String.format(Locale.US, "%,d", data.tokens));
        if (data.lifetimeCost != null) {
            tvUsageLifetime.setVisibility(View.VISIBLE);
            tvUsageLifetime.setText(getString(
                    R.string.usage_lifetime, formatUsageMoney(data.currency, data.lifetimeCost)));
        } else {
            tvUsageLifetime.setVisibility(View.GONE);
        }

        List<ModelUsage> ordered = new ArrayList<>(data.models.values());
        Collections.sort(ordered, (a, b) -> {
            int byTokens = Long.compare(b.tokens, a.tokens);
            if (byTokens != 0) {
                return byTokens;
            }
            int byRequests = Long.compare(b.requests, a.requests);
            if (byRequests != 0) {
                return byRequests;
            }
            return a.name.compareTo(b.name);
        });

        tvUsageBreakdownTitle.setVisibility(View.VISIBLE);
        tvUsageBreakdown.setVisibility(View.VISIBLE);
        if (ordered.isEmpty()) {
            tvUsageBreakdown.setText(R.string.usage_no_data);
            return;
        }
        StringBuilder out = new StringBuilder();
        for (ModelUsage model : ordered) {
            if (model.requests == 0 && model.tokens == 0) {
                continue;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            if (model.tokens > 0) {
                out.append(getString(
                        R.string.usage_breakdown_line,
                        model.name,
                        String.format(Locale.US, "%,d", model.requests),
                        String.format(Locale.US, "%,d", model.tokens)));
            } else {
                out.append(getString(
                        R.string.usage_breakdown_requests_only,
                        model.name,
                        String.format(Locale.US, "%,d", model.requests)));
            }
        }
        tvUsageBreakdown.setText(out.length() == 0 ? getString(R.string.usage_no_data) : out.toString());
    }

    private void confirmDisconnectUsage() {
        if (usageLoading) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.usage_disconnect_title)
                .setMessage(R.string.usage_disconnect_message)
                .setNegativeButton(R.string.dialog_cancel, null)
                .setPositiveButton(R.string.usage_disconnect, (dialog, which) -> {
                    clearUsageToken();
                    savedUsageToken = null;
                    currentUsage = null;
                    etUsageToken.setText("");
                    etUsageToken.clearFocus();
                    hideKeyboardFrom(etUsageToken);
                    updateUsageUi();
                })
                .show();
    }

    private void openUsagePage() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(USAGE_PAGE)));
        } catch (Exception e) {
            showUsageStatus(getString(R.string.usage_err_browser), true);
        }
    }

    private void showUsageHelp() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.usage_help_title)
                .setMessage(R.string.usage_help_body)
                .setNegativeButton(R.string.usage_help_close, null)
                .setPositiveButton(R.string.usage_help_copy, (dialog, which) -> {
                    ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("userToken command", TOKEN_HELPER_COMMAND));
                        Toast.makeText(this, R.string.usage_help_copied, Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void hideKeyboard() {
        hideKeyboardFrom(etKey);
    }

    private void hideKeyboardFrom(View view) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && view != null && view.getWindowToken() != null) {
            imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private String validateKey(String key) {
        if (key.isEmpty()) {
            return getString(R.string.validation_key_empty);
        }
        if (key.length() < 8 || key.length() > 512) {
            return getString(R.string.validation_key_length);
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < 33 || c > 126) {
                return getString(R.string.validation_key_chars);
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

    private String formatTime(long at) {
        return new SimpleDateFormat(getString(R.string.time_format), Locale.getDefault()).format(new Date(at));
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

    private static final class ModelUsage {
        final String name;
        long requests;
        long tokens;
        BigDecimal cost = BigDecimal.ZERO;

        ModelUsage(String name) {
            this.name = name;
        }
    }

    private static final class UsageData {
        String currency;
        long requests;
        long tokens;
        BigDecimal cost = BigDecimal.ZERO;
        BigDecimal lifetimeCost;
        final Map<String, ModelUsage> models = new HashMap<>();

        UsageData(String currency) {
            this.currency = currency;
        }
    }

    private ApiResponse fetchBalance(String apiKey) throws ApiException {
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
                    throw new ApiException(getString(R.string.err_unrecognized_data));
                }
            }

            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                throw new ApiException(getString(R.string.err_redirect));
            }
            switch (code) {
                case 401:
                    throw new ApiException(getString(R.string.err_balance_key_invalid));
                case 402:
                    throw new ApiException(getString(R.string.err_balance_insufficient));
                case 403:
                    throw new ApiException(getString(R.string.err_balance_forbidden));
                case 404:
                    throw new ApiException(getString(R.string.err_balance_not_found));
                case 429:
                    throw new ApiException(getString(R.string.err_rate_limited));
                default:
                    if (code >= 500) {
                        throw new ApiException(getString(R.string.err_service_unavailable));
                    }
                    throw new ApiException(getString(R.string.err_http, code));
            }
        } catch (ApiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new ApiException(getString(R.string.err_timeout));
        } catch (UnknownHostException e) {
            throw new ApiException(getString(R.string.err_no_network));
        } catch (SSLException e) {
            throw new ApiException(getString(R.string.err_ssl));
        } catch (IOException e) {
            throw new ApiException(getString(R.string.err_network));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private String readBody(InputStream input) throws IOException, ApiException {
        try (InputStream in = input; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (out.size() + read > MAX_RESPONSE_BYTES) {
                    throw new ApiException(getString(R.string.err_response_too_large));
                }
                out.write(buffer, 0, read);
            }
            return out.toString("UTF-8");
        }
    }

    private UsageData fetchUsage(String token, int rangeIndex) throws ApiException {
        long[] range = usageRange(rangeIndex);
        String query = "?start=" + range[0] + "&end=" + range[1] + "&tz=" + GMT8_OFFSET_SECONDS;
        JSONObject amountRoot = fetchPlatformJson(BuildConfig.USAGE_API_BASE + USAGE_AMOUNT_PATH + query, token);
        JSONObject costRoot = fetchPlatformJson(BuildConfig.USAGE_API_BASE + USAGE_COST_PATH + query, token);
        UsageData data = parseUsagePayloads(amountRoot, costRoot, range[0], range[1]);
        try {
            data.lifetimeCost = parseLifetimeCost(
                    fetchPlatformJson(BuildConfig.USAGE_API_BASE + USAGE_SUMMARY_PATH, token));
        } catch (Exception ignored) {
            data.lifetimeCost = null;
        }
        return data;
    }

    private JSONObject fetchPlatformJson(String url, String token) throws ApiException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "application/json, text/plain, */*");
            connection.setRequestProperty("Accept-Language",
                    isEnglish() ? "en-US,en;q=0.9,zh-CN;q=0.8" : "zh-CN,zh;q=0.9,en;q=0.8");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Origin", "https://platform.deepseek.com");
            connection.setRequestProperty("Referer", USAGE_PAGE);
            connection.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36");

            int code = connection.getResponseCode();
            if (code == 200) {
                String body = readBody(connection.getInputStream());
                try {
                    return new JSONObject(body);
                } catch (JSONException e) {
                    throw new ApiException(getString(R.string.usage_err_parse));
                }
            }
            if (code == 401 || code == 403) {
                throw new ApiException(getString(R.string.usage_err_invalid_token));
            }
            if (code == 429) {
                throw new ApiException(getString(R.string.usage_err_rate_limited));
            }
            throw new ApiException(getString(R.string.usage_err_http, code));
        } catch (ApiException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new ApiException(getString(R.string.err_timeout));
        } catch (UnknownHostException e) {
            throw new ApiException(getString(R.string.err_no_network));
        } catch (SSLException e) {
            throw new ApiException(getString(R.string.err_ssl));
        } catch (IOException e) {
            throw new ApiException(getString(R.string.err_network));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static long[] usageRange(int index) {
        TimeZone zone = TimeZone.getTimeZone("GMT+8");
        Calendar today = Calendar.getInstance(zone);
        today.set(Calendar.HOUR_OF_DAY, 0);
        today.set(Calendar.MINUTE, 0);
        today.set(Calendar.SECOND, 0);
        today.set(Calendar.MILLISECOND, 0);
        Calendar start = (Calendar) today.clone();
        Calendar end = (Calendar) today.clone();
        switch (index) {
            case 0: // Today
                end.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case 1: // Yesterday
                start.add(Calendar.DAY_OF_MONTH, -1);
                break;
            case 2: // Last 7 days, including today
                start.add(Calendar.DAY_OF_MONTH, -6);
                end.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case 3: // Last 30 days, including today
                start.add(Calendar.DAY_OF_MONTH, -29);
                end.add(Calendar.DAY_OF_MONTH, 1);
                break;
            case 4: // This month
                start.set(Calendar.DAY_OF_MONTH, 1);
                end = (Calendar) start.clone();
                end.add(Calendar.MONTH, 1);
                break;
            case 5: // Last month
                start.set(Calendar.DAY_OF_MONTH, 1);
                end = (Calendar) start.clone();
                start.add(Calendar.MONTH, -1);
                break;
            default:
                start.add(Calendar.DAY_OF_MONTH, -29);
                end.add(Calendar.DAY_OF_MONTH, 1);
                break;
        }
        return new long[] {start.getTimeInMillis() / 1000L, end.getTimeInMillis() / 1000L};
    }

    private void requirePlatformOk(JSONObject root) throws ApiException {
        int code = root.optInt("code", 0);
        JSONObject data = root.optJSONObject("data");
        int bizCode = data == null ? 0 : data.optInt("biz_code", 0);
        if (code == 40002 || code == 40003 || bizCode == 40002 || bizCode == 40003) {
            throw new ApiException(getString(R.string.usage_err_invalid_token));
        }
        if (code != 0 || bizCode != 0) {
            throw new ApiException(getString(R.string.usage_err_generic));
        }
    }

    private UsageData parseUsagePayloads(JSONObject amountRoot, JSONObject costRoot,
                                         long startSeconds, long endSeconds) throws ApiException {
        requirePlatformOk(amountRoot);
        requirePlatformOk(costRoot);
        try {
            JSONObject amountData = amountRoot.getJSONObject("data");
            JSONObject amountBiz = amountData.getJSONObject("biz_data");
            JSONObject costData = costRoot.getJSONObject("data");
            Object costBiz = costData.opt("biz_data");
            JSONObject costBlock = pickCostBlock(costBiz);
            if (costBlock == null) {
                throw new ApiException(getString(R.string.usage_err_parse));
            }
            String currency = costBlock.optString("currency", "CNY").trim().toUpperCase(Locale.ROOT);
            if (!CURRENCY_PATTERN.matcher(currency).matches()) {
                currency = "CNY";
            }
            UsageData result = new UsageData(currency);

            JSONArray series = amountBiz.optJSONArray("series");
            if (series != null) {
                for (int i = 0; i < series.length(); i++) {
                    JSONObject one = series.optJSONObject(i);
                    if (one == null) {
                        continue;
                    }
                    ModelUsage model = model(result, usageModelName(one));
                    JSONArray buckets = one.optJSONArray("buckets");
                    if (buckets == null) {
                        continue;
                    }
                    for (int j = 0; j < buckets.length(); j++) {
                        JSONObject bucket = buckets.optJSONObject(j);
                        if (bucket == null) {
                            continue;
                        }
                        long time = bucket.optLong("time", -1L);
                        if (time < startSeconds || time >= endSeconds) {
                            continue;
                        }
                        JSONObject usage = bucket.optJSONObject("usage");
                        if (usage == null) {
                            continue;
                        }
                        long requests = parseUsageLong(usageScalar(usage.opt("REQUEST")));
                        long cacheHit = parseUsageLong(usageScalar(usage.opt("PROMPT_CACHE_HIT_TOKEN")));
                        long cacheMiss = parseUsageLong(usageScalar(usage.opt("PROMPT_CACHE_MISS_TOKEN")));
                        String responseRaw = usageScalar(usage.opt("RESPONSE_TOKEN"));
                        if (responseRaw == null) {
                            responseRaw = usageScalar(usage.opt("COMPLETION_TOKEN"));
                        }
                        long responseTokens = parseUsageLong(responseRaw);
                        long tokens = addCount(addCount(cacheHit, cacheMiss), responseTokens);
                        model.requests = addCount(model.requests, requests);
                        model.tokens = addCount(model.tokens, tokens);
                        result.requests = addCount(result.requests, requests);
                        result.tokens = addCount(result.tokens, tokens);
                    }
                }
            }

            JSONArray functionSeries = amountBiz.optJSONArray("function_series");
            if (functionSeries != null) {
                for (int i = 0; i < functionSeries.length(); i++) {
                    JSONObject one = functionSeries.optJSONObject(i);
                    if (one == null) {
                        continue;
                    }
                    ModelUsage model = model(result, usageModelName(one));
                    JSONArray buckets = one.optJSONArray("buckets");
                    if (buckets == null) {
                        continue;
                    }
                    for (int j = 0; j < buckets.length(); j++) {
                        JSONObject bucket = buckets.optJSONObject(j);
                        if (bucket == null) {
                            continue;
                        }
                        long time = bucket.optLong("time", -1L);
                        if (time < startSeconds || time >= endSeconds) {
                            continue;
                        }
                        JSONObject usage = bucket.optJSONObject("usage");
                        if (usage == null) {
                            continue;
                        }
                        long calls = parseUsageLong(usageScalar(usage.opt("FUNCTION_CALL")));
                        model.requests = addCount(model.requests, calls);
                        result.requests = addCount(result.requests, calls);
                    }
                }
            }

            JSONArray costSeries = costBlock.optJSONArray("series");
            if (costSeries != null) {
                for (int i = 0; i < costSeries.length(); i++) {
                    JSONObject one = costSeries.optJSONObject(i);
                    if (one == null) {
                        continue;
                    }
                    ModelUsage model = model(result, usageModelName(one));
                    JSONArray buckets = one.optJSONArray("buckets");
                    if (buckets == null) {
                        continue;
                    }
                    for (int j = 0; j < buckets.length(); j++) {
                        JSONObject bucket = buckets.optJSONObject(j);
                        if (bucket == null) {
                            continue;
                        }
                        long time = bucket.optLong("time", -1L);
                        if (time < startSeconds || time >= endSeconds) {
                            continue;
                        }
                        BigDecimal amount = parseUsageDecimal(usageScalar(bucket.opt("cost")));
                        if (amount != null) {
                            model.cost = model.cost.add(amount);
                            result.cost = result.cost.add(amount);
                        }
                    }
                }
            }
            return result;
        } catch (JSONException e) {
            throw new ApiException(getString(R.string.usage_err_parse));
        }
    }

    private static JSONObject pickCostBlock(Object raw) {
        JSONObject first = null;
        JSONObject cny = null;
        JSONObject usd = null;
        if (raw instanceof JSONObject) {
            return (JSONObject) raw;
        }
        if (raw instanceof JSONArray) {
            JSONArray blocks = (JSONArray) raw;
            for (int i = 0; i < blocks.length(); i++) {
                JSONObject block = blocks.optJSONObject(i);
                if (block == null) {
                    continue;
                }
                if (first == null) {
                    first = block;
                }
                String currency = block.optString("currency", "");
                if ("CNY".equalsIgnoreCase(currency)) {
                    cny = block;
                } else if ("USD".equalsIgnoreCase(currency)) {
                    usd = block;
                }
            }
        }
        return cny != null ? cny : (usd != null ? usd : first);
    }

    private static ModelUsage model(UsageData data, String name) {
        ModelUsage model = data.models.get(name);
        if (model == null) {
            model = new ModelUsage(name);
            data.models.put(name, model);
        }
        return model;
    }

    private static String usageModelName(JSONObject series) {
        String name = series.optString("model", "").trim();
        if (name.isEmpty()) {
            name = series.optString("name", "").trim();
        }
        if (name.isEmpty()) {
            name = "unknown";
        }
        if (name.length() > 64) {
            name = name.substring(0, 64);
        }
        return name;
    }

    private static String usageScalar(Object value) {
        if (value == null || value == JSONObject.NULL) {
            return null;
        }
        if (value instanceof JSONObject) {
            Object nested = ((JSONObject) value).opt("value");
            if (nested == null || nested == JSONObject.NULL) {
                return null;
            }
            return String.valueOf(nested);
        }
        return String.valueOf(value);
    }

    private static long parseUsageLong(String value) {
        if (value == null) {
            return 0L;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 20) {
            return 0L;
        }
        try {
            long parsed = Long.parseLong(trimmed);
            return Math.max(0L, parsed);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static long addCount(long a, long b) {
        if (b <= 0L) {
            return a;
        }
        if (a > Long.MAX_VALUE - b) {
            return Long.MAX_VALUE;
        }
        return a + b;
    }

    private static BigDecimal parseUsageDecimal(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || trimmed.length() > 48
                || !USAGE_AMOUNT_PATTERN.matcher(trimmed).matches()) {
            return null;
        }
        try {
            return new BigDecimal(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal parseLifetimeCost(JSONObject summaryRoot) throws ApiException {
        int code = summaryRoot.optInt("code", 0);
        JSONObject data = summaryRoot.optJSONObject("data");
        int bizCode = data == null ? 0 : data.optInt("biz_code", 0);
        if (code != 0 || bizCode != 0) {
            return null;
        }
        JSONObject biz = data == null ? null : data.optJSONObject("biz_data");
        if (biz == null) {
            return null;
        }
        JSONArray costs = biz.optJSONArray("monthly_costs");
        if (costs == null) {
            return null;
        }
        BigDecimal total = null;
        for (int i = 0; i < costs.length(); i++) {
            JSONObject item = costs.optJSONObject(i);
            if (item == null) {
                continue;
            }
            BigDecimal amount = parseUsageDecimal(usageScalar(item.opt("amount")));
            if (amount != null) {
                total = total == null ? amount : total.add(amount);
            }
        }
        return total;
    }

    private static String formatUsageMoney(String currency, BigDecimal value) {
        if (value == null) {
            return "--";
        }
        try {
            BigDecimal rounded = value.setScale(2, RoundingMode.HALF_UP);
            if (rounded.abs().precision() > 30) {
                return "--";
            }
            return symbolPrefix(currency) + rounded.toPlainString();
        } catch (ArithmeticException e) {
            return "--";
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

    private SecretKey existingSecretKey(String alias) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (!keyStore.containsAlias(alias)) {
            return null;
        }
        return (SecretKey) keyStore.getKey(alias, null);
    }

    private SecretKey getOrCreateSecretKey(String alias) throws Exception {
        SecretKey existing = existingSecretKey(alias);
        if (existing != null) {
            return existing;
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build();
        generator.init(spec);
        return generator.generateKey();
    }

    private String encryptForStorage(String alias, String plaintext) throws Exception {
        SecretKey key = getOrCreateSecretKey(alias);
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

    private String decryptForStorage(String alias, String encoded) throws Exception {
        byte[] blob = Base64.decode(encoded, Base64.NO_WRAP);
        if (blob.length < 1 + 12 + 16 || blob[0] != 1) {
            throw new IllegalStateException("Invalid stored secret");
        }
        SecretKey key = existingSecretKey(alias);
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
            String encoded = encryptForStorage(KEY_ALIAS, secret);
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
            return decryptForStorage(KEY_ALIAS, encoded);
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
        deleteKeyStoreEntry(KEY_ALIAS);
    }

    private boolean saveUsageToken(String token) {
        try {
            String encoded = encryptForStorage(USAGE_KEY_ALIAS, token);
            return getSharedPreferences(SECURE_PREFS, MODE_PRIVATE).edit()
                    .putString(USAGE_SECURE_ENTRY, encoded).commit();
        } catch (Exception e) {
            return false;
        }
    }

    private String loadUsageToken() {
        SharedPreferences secure = getSharedPreferences(SECURE_PREFS, MODE_PRIVATE);
        String encoded = secure.getString(USAGE_SECURE_ENTRY, null);
        if (encoded == null) {
            return null;
        }
        try {
            return decryptForStorage(USAGE_KEY_ALIAS, encoded);
        } catch (KeyPermanentlyInvalidatedException | UnrecoverableKeyException e) {
            clearUsageToken();
            return null;
        } catch (IllegalArgumentException | IllegalStateException
                 | AEADBadTagException | InvalidAlgorithmParameterException e) {
            secure.edit().remove(USAGE_SECURE_ENTRY).commit();
            return null;
        } catch (Exception e) {
            // Likely a transient Keystore failure; keep the token for a later retry.
            return null;
        }
    }

    private void clearUsageToken() {
        getSharedPreferences(SECURE_PREFS, MODE_PRIVATE).edit().remove(USAGE_SECURE_ENTRY).commit();
        deleteKeyStoreEntry(USAGE_KEY_ALIAS);
    }

    private void deleteKeyStoreEntry(String alias) {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias);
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
