package com.apibalance.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.security.keystore.KeyGenParameterSpec;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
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
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.SSLException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/* JADX INFO: loaded from: classes.dex */
public final class MainActivity extends Activity {
    private static final long AUTO_REFRESH_MS = 300000;
    private static final String KEY_ALIAS = "apibalance_api_key_v1";
    private static final String KEY_PAGE = "https://platform.deepseek.com/api_keys";
    private static final int MAX_RESPONSE_BYTES = 131072;
    private static final String PREF_CACHE = "cache_payload";
    private static final String PREF_KEY_ID = "cache_key_id";
    private static final String PREF_TIME = "cache_time";
    private static final String SECURE_ENTRY = "api_key";
    private static final String SECURE_PREFS = "secure_credentials";
    private static final String STATE_PREFS = "balance_state";
    private Button btnClear;
    private Button btnGetKey;
    private Button btnRefresh;
    private Button btnSave;
    private String currentPayload;
    private EditText etKey;
    private ExecutorService io;
    private View keyContainer;
    private long lastAttemptAt;
    private long lastUpdated;
    private boolean loading;
    private SharedPreferences prefs;
    private String savedKey;
    private ScrollView scrollView;
    private TextView tvAmount;
    private TextView tvDetail;
    private TextView tvStatus;
    private TextView tvUpdated;
    private Handler ui;

    /* JADX INFO: Access modifiers changed from: private */
    static final class ApiException extends Exception {
        ApiException(String str) {
            super(str);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    static final class ApiResponse {
        final BalanceData balance;
        final String payload;

        ApiResponse(BalanceData balanceData, String str) {
            this.balance = balanceData;
            this.payload = str;
        }
    }

    private static final class BalanceData {
        final boolean available;
        final List<BalanceEntry> balances;

        BalanceData(boolean z, List<BalanceEntry> list) {
            this.available = z;
            this.balances = list;
        }
    }

    private static final class BalanceEntry {
        final String currency;
        final BigDecimal granted;
        final BigDecimal toppedUp;
        final BigDecimal total;

        BalanceEntry(String str, BigDecimal bigDecimal, BigDecimal bigDecimal2, BigDecimal bigDecimal3) {
            this.currency = str;
            this.total = bigDecimal;
            this.granted = bigDecimal2;
            this.toppedUp = bigDecimal3;
        }
    }

    private void clearCacheState() {
        this.prefs.edit().remove(PREF_CACHE).remove(PREF_TIME).remove(PREF_KEY_ID).apply();
        this.currentPayload = null;
        this.lastUpdated = 0L;
    }

    private void clearSecret() {
        getSharedPreferences(SECURE_PREFS, 0).edit().remove(SECURE_ENTRY).commit();
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS);
            }
        } catch (Exception unused) {
        }
    }

    private void configureWindow() {
        Window window = getWindow();
        window.addFlags(Integer.MIN_VALUE);
        window.setStatusBarColor(getColor(R.color.primary_dark));
        if (Build.VERSION.SDK_INT < 26) {
            window.setNavigationBarColor(getColor(R.color.primary_dark));
        } else {
            window.setNavigationBarColor(getColor(R.color.page_bg));
            window.getDecorView().setSystemUiVisibility(16);
        }
    }

    private void confirmClear() {
        if (this.loading) {
            return;
        }
        new AlertDialog.Builder(this).setTitle("清除本机密钥？").setMessage("API 密钥和余额缓存会从本机删除。你在 DeepSeek 平台创建的密钥仍然有效。").setNegativeButton("取消", (DialogInterface.OnClickListener) null).setPositiveButton("清除", new DialogInterface.OnClickListener() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda1
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                this.f$0.lambda$confirmClear$11(dialogInterface, i);
            }
        }).show();
    }

    private SecretKey existingSecretKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        }
        return null;
    }

    private static ApiResponse fetchBalance(String str) throws Throwable {
        HttpURLConnection httpURLConnection = null;
        try {
            try {
                HttpURLConnection httpURLConnection2 = (HttpURLConnection) new URL(BuildConfig.BALANCE_API_URL).openConnection();
                try {
                    httpURLConnection2.setRequestMethod("GET");
                    httpURLConnection2.setConnectTimeout(15000);
                    httpURLConnection2.setReadTimeout(15000);
                    httpURLConnection2.setInstanceFollowRedirects(false);
                    httpURLConnection2.setUseCaches(false);
                    httpURLConnection2.setRequestProperty("Accept", "application/json");
                    httpURLConnection2.setRequestProperty("Authorization", "Bearer " + str);
                    httpURLConnection2.setRequestProperty("User-Agent", "ApiBalance/1.0");
                    int responseCode = httpURLConnection2.getResponseCode();
                    if (responseCode == 200) {
                        String body = readBody(httpURLConnection2.getInputStream());
                        try {
                            ApiResponse apiResponse = new ApiResponse(parseBalance(body), body);
                            if (httpURLConnection2 != null) {
                                httpURLConnection2.disconnect();
                            }
                            return apiResponse;
                        } catch (JSONException unused) {
                            throw new ApiException("服务返回的数据无法识别，请稍后重试。");
                        }
                    }
                    if (responseCode == 301 || responseCode == 302 || responseCode == 303 || responseCode == 307 || responseCode == 308) {
                        throw new ApiException("接口返回了重定向，已拒绝继续请求。");
                    }
                    if (responseCode == 429) {
                        throw new ApiException("请求过于频繁，请稍后再试。");
                    }
                    switch (responseCode) {
                        case 401:
                            throw new ApiException("API 密钥无效或已失效，请检查后重试。");
                        case 402:
                            throw new ApiException("账户余额不足，暂时无法调用 API。");
                        case 403:
                            throw new ApiException("无权查询余额，请确认密钥所属账户。");
                        case 404:
                            throw new ApiException("余额接口不存在，请稍后重试。");
                        default:
                            if (responseCode >= 500) {
                                throw new ApiException("DeepSeek 服务暂时不可用，请稍后再试。");
                            }
                            throw new ApiException("查询失败（HTTP " + responseCode + "）。");
                    }
                } catch (ApiException e) {
                    throw e;
                } catch (SocketTimeoutException unused2) {
                    throw new ApiException("请求超时，请检查网络后重试。");
                } catch (UnknownHostException unused3) {
                    throw new ApiException("无法连接网络，请检查网络后重试。");
                } catch (SSLException unused4) {
                    throw new ApiException("安全连接失败，请检查网络或系统时间。");
                } catch (IOException unused5) {
                    throw new ApiException("网络请求失败，请检查网络后重试。");
                } catch (Throwable th) {
                    th = th;
                    httpURLConnection = httpURLConnection2;
                    if (httpURLConnection != null) {
                        httpURLConnection.disconnect();
                    }
                    throw th;
                }
            } catch (Throwable th2) {
                th = th2;
            }
        } catch (ApiException e2) {
            throw e2;
        } catch (SocketTimeoutException unused6) {
        } catch (UnknownHostException unused7) {
        } catch (SSLException unused8) {
        } catch (IOException unused9) {
        }
    }

    private static String formatAmount(BigDecimal bigDecimal) {
        return bigDecimal.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String formatTime(long j) {
        return new SimpleDateFormat("MM月dd日 HH:mm", Locale.CHINA).format(new Date(j));
    }

    private SecretKey getOrCreateSecretKey() throws Exception {
        SecretKey secretKeyExistingSecretKey = existingSecretKey();
        if (secretKeyExistingSecretKey != null) {
            return secretKeyExistingSecretKey;
        }
        KeyGenerator keyGenerator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        keyGenerator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, 3).setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return keyGenerator.generateKey();
    }

    private void hideKeyboard() {
        InputMethodManager inputMethodManager = (InputMethodManager) getSystemService("input_method");
        if (inputMethodManager != null) {
            inputMethodManager.hideSoftInputFromWindow(this.etKey.getWindowToken(), 0);
        }
    }

    private static String keyId(String str) {
        try {
            byte[] bArrDigest = MessageDigest.getInstance("SHA-256").digest(str.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bArrDigest.length * 2);
            for (byte b : bArrDigest) {
                sb.append(String.format(Locale.US, "%02x", Integer.valueOf(b & 255)));
            }
            return sb.toString();
        } catch (Exception unused) {
            return "";
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$confirmClear$11(DialogInterface dialogInterface, int i) {
        clearSecret();
        this.savedKey = null;
        clearCacheState();
        this.lastAttemptAt = 0L;
        resetDisplay();
        this.etKey.setText("");
        this.etKey.clearFocus();
        hideKeyboard();
        updateKeyUi();
        setBusy(false);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setupListeners$0(View view) {
        onRefreshClicked();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setupListeners$1(View view) {
        saveAndQuery();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setupListeners$2(View view) {
        openKeyPage();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setupListeners$3(View view) {
        confirmClear();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ boolean lambda$setupListeners$4(TextView textView, int i, KeyEvent keyEvent) {
        if (i != 6) {
            return false;
        }
        saveAndQuery();
        return true;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setupListeners$5() {
        View view = this.keyContainer;
        if (view != null) {
            this.scrollView.smoothScrollTo(0, Math.max(0, view.getTop() - 16));
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$setupListeners$6(View view, boolean z) {
        if (z) {
            view.postDelayed(new Runnable() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$setupListeners$5();
                }
            }, 250L);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startQuery$10(final String str) {
        try {
            final ApiResponse apiResponseFetchBalance = fetchBalance(str);
            this.ui.post(new Runnable() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda9
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$startQuery$7(str, apiResponseFetchBalance);
                }
            });
        } catch (ApiException e) {
            this.ui.post(new Runnable() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda10
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$startQuery$8(str, e);
                }
            });
        } catch (Throwable unused) {
            this.ui.post(new Runnable() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda11
                @Override // java.lang.Runnable
                public final void run() {
                    this.f$0.lambda$startQuery$9(str);
                }
            });
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startQuery$7(String str, ApiResponse apiResponse) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        this.loading = false;
        setBusy(false);
        if (str.equals(this.savedKey)) {
            long jCurrentTimeMillis = System.currentTimeMillis();
            this.currentPayload = apiResponse.payload;
            this.lastUpdated = jCurrentTimeMillis;
            this.prefs.edit().putString(PREF_CACHE, apiResponse.payload).putLong(PREF_TIME, jCurrentTimeMillis).putString(PREF_KEY_ID, keyId(str)).apply();
            renderBalance(apiResponse.balance);
            this.tvUpdated.setText("更新于 " + formatTime(jCurrentTimeMillis));
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startQuery$8(String str, ApiException apiException) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        this.loading = false;
        setBusy(false);
        if (str.equals(this.savedKey)) {
            showMessage(apiException.getMessage() + (this.currentPayload != null ? " 已保留上次查询结果。" : ""), true);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$startQuery$9(String str) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        this.loading = false;
        setBusy(false);
        if (str.equals(this.savedKey)) {
            showMessage("查询失败，请稍后重试。", true);
        }
    }

    private String loadSecret() {
        SharedPreferences sharedPreferences = getSharedPreferences(SECURE_PREFS, 0);
        String string = sharedPreferences.getString(SECURE_ENTRY, null);
        if (string == null) {
            return null;
        }
        try {
            byte[] bArrDecode = Base64.decode(string, 2);
            if (bArrDecode.length < 29 || bArrDecode[0] != 1) {
                throw new IllegalStateException("Invalid stored secret");
            }
            SecretKey secretKeyExistingSecretKey = existingSecretKey();
            if (secretKeyExistingSecretKey == null) {
                throw new IllegalStateException("Missing key");
            }
            byte[] bArrCopyOfRange = Arrays.copyOfRange(bArrDecode, 1, 13);
            byte[] bArrCopyOfRange2 = Arrays.copyOfRange(bArrDecode, 13, bArrDecode.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(2, secretKeyExistingSecretKey, new GCMParameterSpec(128, bArrCopyOfRange));
            return new String(cipher.doFinal(bArrCopyOfRange2), StandardCharsets.UTF_8);
        } catch (Exception unused) {
            sharedPreferences.edit().remove(SECURE_ENTRY).commit();
            return null;
        }
    }

    private static String money(String str, BigDecimal bigDecimal) {
        return symbolPrefix(str) + formatAmount(bigDecimal);
    }

    private static String normalize(String str) {
        return str == null ? "" : str.trim();
    }

    private void onRefreshClicked() {
        if (this.loading) {
            return;
        }
        String strNormalize = normalize(this.etKey.getText().toString());
        String str = this.savedKey;
        if (str == null) {
            showMessage("请先填写 API 密钥并点击「保存并查询」。", true);
            this.etKey.requestFocus();
        } else if (strNormalize.equals(str)) {
            startQuery(this.savedKey);
        } else {
            showMessage("密钥有修改，请先点击「保存并查询」。", true);
            this.etKey.requestFocus();
        }
    }

    private void openKeyPage() {
        try {
            startActivity(new Intent("android.intent.action.VIEW", Uri.parse(KEY_PAGE)));
        } catch (Exception unused) {
            showMessage("无法打开浏览器，请手动访问 platform.deepseek.com 获取 API 密钥。", true);
        }
    }

    private static BalanceData parseBalance(String str) throws JSONException {
        JSONObject jSONObject = new JSONObject(str);
        Object objOpt = jSONObject.opt("is_available");
        Object objOpt2 = jSONObject.opt("balance_infos");
        if (!(objOpt instanceof Boolean) || !(objOpt2 instanceof JSONArray)) {
            throw new JSONException("Missing balance fields");
        }
        JSONArray jSONArray = (JSONArray) objOpt2;
        ArrayList arrayList = new ArrayList();
        for (int i = 0; i < jSONArray.length(); i++) {
            JSONObject jSONObject2 = jSONArray.getJSONObject(i);
            String upperCase = jSONObject2.getString("currency").trim().toUpperCase(Locale.ROOT);
            if (upperCase.isEmpty()) {
                throw new JSONException("Invalid currency");
            }
            arrayList.add(new BalanceEntry(upperCase, parseMoney(jSONObject2.getString("total_balance")), parseMoney(jSONObject2.optString("granted_balance", "0")), parseMoney(jSONObject2.optString("topped_up_balance", "0"))));
        }
        return new BalanceData(((Boolean) objOpt).booleanValue(), arrayList);
    }

    private static BigDecimal parseMoney(String str) throws JSONException {
        if (str == null) {
            throw new JSONException("Missing amount");
        }
        try {
            return new BigDecimal(str.trim());
        } catch (NumberFormatException unused) {
            throw new JSONException("Invalid amount");
        }
    }

    private static String readBody(InputStream inputStream) throws ApiException, IOException {
        try {
            ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
            try {
                byte[] bArr = new byte[4096];
                while (true) {
                    int i = inputStream.read(bArr);
                    if (i == -1) {
                        String string = byteArrayOutputStream.toString("UTF-8");
                        byteArrayOutputStream.close();
                        if (inputStream != null) {
                            inputStream.close();
                        }
                        return string;
                    }
                    if (byteArrayOutputStream.size() + i > MAX_RESPONSE_BYTES) {
                        throw new ApiException("接口返回内容过大，已停止读取。");
                    }
                    byteArrayOutputStream.write(bArr, 0, i);
                }
            } catch (Throwable th) {
                try {
                    byteArrayOutputStream.close();
                } catch (Throwable th2) {
                    th.addSuppressed(th2);
                }
                throw th;
            }
        } catch (Throwable th3) {
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (Throwable th4) {
                    th3.addSuppressed(th4);
                }
            }
            throw th3;
        }
    }

    private void renderAmount(BalanceEntry balanceEntry) {
        float f;
        String strSymbolPrefix = symbolPrefix(balanceEntry.currency);
        String str = strSymbolPrefix + formatAmount(balanceEntry.total);
        if (str.length() > 18) {
            f = 24.0f;
        } else if (str.length() > 15) {
            f = 28.0f;
        } else {
            f = str.length() > 12 ? 32.0f : 40.0f;
        }
        this.tvAmount.setTextSize(2, f);
        SpannableString spannableString = new SpannableString(str);
        spannableString.setSpan(new RelativeSizeSpan(0.62f), 0, strSymbolPrefix.length(), 33);
        spannableString.setSpan(new ForegroundColorSpan(getColor(R.color.text_secondary)), 0, strSymbolPrefix.length(), 33);
        this.tvAmount.setText(spannableString);
    }

    private void renderBalance(BalanceData balanceData) {
        BalanceEntry next;
        Iterator<BalanceEntry> it = balanceData.balances.iterator();
        do {
            if (!it.hasNext()) {
                next = null;
                break;
            }
            next = it.next();
        } while (!"CNY".equals(next.currency));
        if (next == null && !balanceData.balances.isEmpty()) {
            next = balanceData.balances.get(0);
        }
        if (next == null) {
            this.tvAmount.setText("暂无余额明细");
            this.tvAmount.setTextSize(2, 24.0f);
        } else {
            renderAmount(next);
        }
        StringBuilder sb = new StringBuilder();
        if (next == null) {
            sb.append("接口没有返回余额明细。");
        } else {
            sb.append("充值 ");
            sb.append(money(next.currency, next.toppedUp));
            sb.append("   ·   赠送 ");
            sb.append(money(next.currency, next.granted));
            for (BalanceEntry balanceEntry : balanceData.balances) {
                if (balanceEntry != next) {
                    sb.append("\n另有 ");
                    sb.append(money(balanceEntry.currency, balanceEntry.total));
                    sb.append("（充值 ");
                    sb.append(money(balanceEntry.currency, balanceEntry.toppedUp));
                    sb.append("，赠送 ");
                    sb.append(money(balanceEntry.currency, balanceEntry.granted));
                    sb.append("）");
                }
            }
        }
        this.tvDetail.setText(sb.toString());
        this.tvDetail.setTextColor(getColor(R.color.text_secondary));
        if (balanceData.available) {
            this.tvStatus.setText("可调用");
            this.tvStatus.setBackgroundResource(R.drawable.bg_pill_ok);
            this.tvStatus.setTextColor(getColor(R.color.ok_text));
        } else {
            this.tvStatus.setText("余额不足");
            this.tvStatus.setBackgroundResource(R.drawable.bg_pill_low);
            this.tvStatus.setTextColor(getColor(R.color.low_text));
        }
    }

    private void resetDisplay() {
        this.currentPayload = null;
        this.lastUpdated = 0L;
        this.tvAmount.setText("¥ --");
        this.tvAmount.setTextSize(2, 40.0f);
        this.tvDetail.setText("保存 API 密钥后即可查询余额");
        this.tvDetail.setTextColor(getColor(R.color.text_secondary));
        this.tvStatus.setText("未查询");
        this.tvStatus.setBackgroundResource(R.drawable.bg_pill_idle);
        this.tvStatus.setTextColor(getColor(R.color.idle_text));
        this.tvUpdated.setText("尚未查询");
    }

    private boolean restoreCache(String str) {
        if (!keyId(str).equals(this.prefs.getString(PREF_KEY_ID, null))) {
            return false;
        }
        String string = this.prefs.getString(PREF_CACHE, null);
        long j = this.prefs.getLong(PREF_TIME, 0L);
        if (string != null && j > 0) {
            try {
                BalanceData balance = parseBalance(string);
                this.currentPayload = string;
                this.lastUpdated = j;
                renderBalance(balance);
                this.tvUpdated.setText("更新于 " + formatTime(j));
                return true;
            } catch (JSONException unused) {
                clearCacheState();
            }
        }
        return false;
    }

    private void saveAndQuery() {
        if (this.loading) {
            return;
        }
        String strNormalize = normalize(this.etKey.getText().toString());
        String strValidateKey = validateKey(strNormalize);
        if (strValidateKey != null) {
            showMessage(strValidateKey, true);
            this.etKey.requestFocus();
            return;
        }
        if (!saveSecret(strNormalize)) {
            showMessage("无法安全保存密钥（系统密钥库不可用），请重试。", true);
            return;
        }
        boolean zEquals = strNormalize.equals(this.savedKey);
        this.savedKey = strNormalize;
        if (!zEquals) {
            clearCacheState();
            resetDisplay();
        }
        hideKeyboard();
        this.etKey.clearFocus();
        updateKeyUi();
        startQuery(strNormalize);
    }

    private boolean saveSecret(String str) {
        try {
            SecretKey orCreateSecretKey = getOrCreateSecretKey();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(1, orCreateSecretKey);
            byte[] bArrDoFinal = cipher.doFinal(str.getBytes(StandardCharsets.UTF_8));
            byte[] iv = cipher.getIV();
            byte[] bArr = new byte[iv.length + 1 + bArrDoFinal.length];
            bArr[0] = 1;
            System.arraycopy(iv, 0, bArr, 1, iv.length);
            System.arraycopy(bArrDoFinal, 0, bArr, iv.length + 1, bArrDoFinal.length);
            return getSharedPreferences(SECURE_PREFS, 0).edit().putString(SECURE_ENTRY, Base64.encodeToString(bArr, 2)).commit();
        } catch (Exception unused) {
            return false;
        }
    }

    private void setBusy(boolean z) {
        this.btnRefresh.setEnabled(!z);
        this.btnSave.setEnabled(!z);
        this.btnGetKey.setEnabled(!z);
        this.etKey.setEnabled(!z);
        this.btnClear.setEnabled(!z);
        this.btnRefresh.setText(z ? "查询中…" : "刷新余额");
        this.btnRefresh.setAlpha(z ? 0.65f : 1.0f);
        this.btnSave.setAlpha(z ? 0.55f : 1.0f);
        this.btnClear.setAlpha((z || this.savedKey == null) ? 0.4f : 1.0f);
    }

    private void setupListeners() {
        this.btnRefresh.setOnClickListener(new View.OnClickListener() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda3
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$setupListeners$0(view);
            }
        });
        this.btnSave.setOnClickListener(new View.OnClickListener() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda4
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$setupListeners$1(view);
            }
        });
        this.btnGetKey.setOnClickListener(new View.OnClickListener() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda5
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$setupListeners$2(view);
            }
        });
        this.btnClear.setOnClickListener(new View.OnClickListener() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda6
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$setupListeners$3(view);
            }
        });
        this.etKey.setOnEditorActionListener(new TextView.OnEditorActionListener() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda7
            @Override // android.widget.TextView.OnEditorActionListener
            public final boolean onEditorAction(TextView textView, int i, KeyEvent keyEvent) {
                return this.f$0.lambda$setupListeners$4(textView, i, keyEvent);
            }
        });
        this.etKey.setOnFocusChangeListener(new View.OnFocusChangeListener() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda8
            @Override // android.view.View.OnFocusChangeListener
            public final void onFocusChange(View view, boolean z) {
                this.f$0.lambda$setupListeners$6(view, z);
            }
        });
    }

    private void showMessage(String str, boolean z) {
        this.tvDetail.setText(str);
        this.tvDetail.setTextColor(getColor(z ? R.color.danger : R.color.text_secondary));
    }

    private void startQuery(final String str) {
        if (this.loading || str == null) {
            return;
        }
        this.loading = true;
        this.lastAttemptAt = System.currentTimeMillis();
        setBusy(true);
        showMessage("正在查询…", false);
        this.io.execute(new Runnable() { // from class: com.apibalance.app.MainActivity$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$startQuery$10(str);
            }
        });
    }

    private static String symbolPrefix(String str) {
        if ("CNY".equals(str)) {
            return "¥ ";
        }
        if ("USD".equals(str)) {
            return "$ ";
        }
        return str + " ";
    }

    private void updateKeyUi() {
        this.btnClear.setVisibility(this.savedKey == null ? 8 : 0);
    }

    private static String validateKey(String str) {
        if (str.isEmpty()) {
            return "请输入 API 密钥。";
        }
        if (str.length() < 8 || str.length() > 512) {
            return "API 密钥长度应为 8–512 个字符。";
        }
        for (int i = 0; i < str.length(); i++) {
            char cCharAt = str.charAt(i);
            if (cCharAt < '!' || cCharAt > '~') {
                return "API 密钥只能包含可见英文字符，请检查空格或换行。";
            }
        }
        return null;
    }

    @Override // android.app.Activity
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        configureWindow();
        setContentView(R.layout.activity_main);
        this.prefs = getSharedPreferences(STATE_PREFS, 0);
        this.io = Executors.newSingleThreadExecutor();
        this.ui = new Handler(Looper.getMainLooper());
        this.etKey = (EditText) findViewById(R.id.etKey);
        this.scrollView = (ScrollView) findViewById(R.id.scrollView);
        this.tvAmount = (TextView) findViewById(R.id.tvAmount);
        this.tvDetail = (TextView) findViewById(R.id.tvDetail);
        this.tvStatus = (TextView) findViewById(R.id.tvStatus);
        this.tvUpdated = (TextView) findViewById(R.id.tvUpdated);
        this.btnRefresh = (Button) findViewById(R.id.btnRefresh);
        this.btnSave = (Button) findViewById(R.id.btnSave);
        this.btnGetKey = (Button) findViewById(R.id.btnGetKey);
        this.btnClear = (Button) findViewById(R.id.btnClear);
        this.keyContainer = findViewById(R.id.keyCard);
        String strLoadSecret = loadSecret();
        this.savedKey = strLoadSecret;
        if (strLoadSecret != null) {
            this.etKey.setText(strLoadSecret);
            this.etKey.setSelection(this.savedKey.length());
            if (!restoreCache(this.savedKey)) {
                resetDisplay();
            }
        } else {
            resetDisplay();
        }
        updateKeyUi();
        setBusy(false);
        setupListeners();
    }

    @Override // android.app.Activity
    protected void onDestroy() {
        ExecutorService executorService = this.io;
        if (executorService != null) {
            executorService.shutdownNow();
        }
        Handler handler = this.ui;
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        super.onDestroy();
    }

    @Override // android.app.Activity
    protected void onResume() {
        super.onResume();
        String str = this.savedKey;
        if (str == null || this.loading || !str.equals(normalize(this.etKey.getText().toString())) || System.currentTimeMillis() - this.lastAttemptAt <= AUTO_REFRESH_MS) {
            return;
        }
        startQuery(this.savedKey);
    }
}
