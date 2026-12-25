# API Balance & Usage

English | [Chinese](README.md)

A native Android utility: enter a DeepSeek API key to query your balance; optionally connect platform usage to see the spend, API request count, Tokens, and per-call-type breakdown corresponding to the official "Usage" page. Switch between Chinese and English with one tap. No third-party SDKs; uses only the Android framework.

![Chinese UI](screenshots/success.png)

![Usage information](screenshots/usage-zh.png)

![English UI](screenshots/english.png)

> The screenshots use demo data from the local mock, not data from any real account.

## Installation and usage

- Installer: [dist/ApiBalance-1.1.0.apk](dist/ApiBalance-1.1.0.apk), version `1.1.0` (versionCode `3`), requires Android 6.0 (API 23) or later. The older 1.0.0 / 1.0.1 builds are kept for comparison.
- First launch: tap "No key? Get one on DeepSeek Open Platform", or create an API key at [DeepSeek Open Platform](https://platform.deepseek.com/api_keys), paste it in, and tap "Save & check".
- Balance display: whether calls are available, total available balance, topped-up balance, granted balance, and update time. Opening the app again or tapping "Refresh balance" queries again.
- The language button at the top right (`EN` / Chinese) switches the whole page immediately (including error messages, status labels, and date formats). The choice is stored locally and persists after restart.
- "Usage" defaults to "Last 30 days" and can switch between Today, Yesterday, Last 7 days, Last 30 days, This month, and Last month. It shows lifetime spend, spend for the selected period, API request count, Tokens, and request and Token details by call type (model / tool call).
- At the bottom is "Open official usage page", which goes directly to `https://platform.deepseek.com/usage` for dashboards, filters, and export.

### Connecting platform usage

A regular `sk-` API key can query the balance only and **cannot** read official usage. DeepSeek currently does not offer a public usage API; this app reads the platform endpoints used by the official usage page itself, so it needs the `userToken` from a logged-in website session.

1. Open [platform.deepseek.com/usage](https://platform.deepseek.com/usage) in a desktop browser and sign in.
2. Press F12 to open Developer Tools and switch to the Console tab.
3. Run the following and copy the output (a long string):

   ```javascript
   JSON.parse(localStorage.getItem("userToken")).value
   ```

4. Return to the app, paste it into "Platform usage token (optional)", and tap "Save & load usage". In the app, "How to get the token" shows the same steps and copies the helper command with one tap.
5. To replace it, paste a new token directly. To stop using it, tap "Disconnect usage" and confirm.

**Token safety**: `userToken` is equivalent to a website login credential. Do not screenshot it, share it, or commit it to a repository. The app encrypts it with a separate AndroidKeyStore AES-256-GCM key, does not write it to logs, and sends it only to the `platform.deepseek.com` usage endpoints; it is never sent to any third party. "Disconnect usage" removes the stored platform token and current usage data; the API key and balance are unaffected. The screenshots contain no real tokens.

**Limits**: usage is an account-level aggregate (all projects / all API keys). The official site's per-project and per-API-key filters, export, and full charts are not included; use "Open official usage page" on the official site for those. The platform endpoints are not a documented public API and may change or stop working. Balance queries keep working if that happens, and the app shows an error. Times are always GMT+8, and data may be delayed by 5 minutes. If the platform endpoint is unavailable, the lifetime spend row is hidden.

## Behavior and security

- Balance endpoint: `GET https://api.deepseek.com/user/balance`, `Authorization: Bearer <API Key>`; response fields `is_available`, `balance_infos`. See the [DeepSeek API docs](https://api-docs.deepseek.com/api/get-user-balance/).
- Usage endpoints (platform website endpoints, not a public API): `/api/v0/usage/by_api_key/amount`, `/api/v0/usage/by_api_key/cost`, and `/api/v0/users/get_user_summary`, requested with `Authorization: Bearer <userToken>`. The app only aggregates what it displays and does not use unrelated response data such as API key names.
- Read-only queries; no model calls, no model tokens consumed, and no third-party servers. The usage endpoints read existing usage under platform rules and do not initiate model requests.
- Only `android.permission.INTERNET` is requested; there are no auto-start components, background services, receivers, widgets, storage permissions, or third-party SDKs.
- The API key and platform token are encrypted with separate AndroidKeystore AES-256-GCM keys and stored in the app's private storage; system backup and cleartext HTTP are disabled; redirects are not followed; nothing is written to logs.
- The balance cache is also encrypted with AES-256-GCM in private storage, with a random salt for the cache index; changing or clearing the API key clears the balance cache. Usage results stay only in memory for the current screen and are not written to a disk cache.
- Release and Debug are separate: Debug points both the balance and usage endpoints at a local mock; Release connects only to the official HTTPS endpoints.
- This is not an official DeepSeek application.

## 1.1.0 additions and verification record

- Added the "Usage" card: period selector, lifetime spend / spend / API request count / Tokens totals, per-call-type breakdown, plus saving, querying, help, expiration feedback, and disconnecting the platform usage token.
- All user-facing strings are resources: `values/` is Chinese and `values-en/` is English. The top language button switches immediately and persists; on first launch the app uses English when the system default language is not Chinese.
- Verified on MuMu 15 (Android 15) with the Debug build and local mock:
  - Chinese -> English -> Chinese switching; the language persists after restart; after switching, the current balance and usage reload correctly and the page returns to the top.
  - After saving the API key, the balance shows `¥ 88.88` with status "Available"; the balance cache is restored across restarts.
  - Usage returns `¥ 1.68`, `1,234` requests, `5,678,901` Tokens, and `¥ 12.84` lifetime spend; by call type, `deepseek-flash` has 1,200 requests, `tool-search` 30 requests, and `tool-fetch` 4 requests. `FUNCTION_CALL` values from `function_series` are included in the total request count.
  - After selecting "Last 7 days", the request window changes from 30 days to 7 days, with `tz=28800`; the mock recorded the correct `start/end`.
  - Empty and too-short tokens show validation messages. After an invalid token is saved, the app shows "The platform token is invalid or expired. Please get a new one." while the process stays alive and the previous usage remains.
  - Confirming "Disconnect usage" clears the platform token and usage display while keeping the API key and balance; only the `api_key` ciphertext remains in `secure_credentials.xml`.
  - In Debug private storage, `api_key` and `usage_token` are both Base64 ciphertext with no test-token plaintext; the balance cache contains no plaintext JSON either.
- Final Release smoke test (real endpoints plus a fake token): the platform rejected the invalid token, and the app showed the correct error in English and Chinese. No real personal token or account data was used. Test data in the Release APK has been cleared.
- Release signature verification passed (v1 + v2). The release manifest contains only `INTERNET`, `usesCleartextTraffic=false`, `allowBackup=false`, and exports only `MainActivity`.
- 1.1.0 file SHA-256: `b5e0d7b8b870ba6368662b3391040409d23044561c1ff649283ca3f2bd656f74`.

![Error state (previous result kept)](screenshots/error.png)

## 1.0.1 fixes (preserved record)

- Amounts accept only 1-24 integer digits and at most 12 decimal places; scientific notation, negative values, and overlong numbers are rejected. The balance list is capped at 32 entries, and currency codes must be 2-8 letters. `formatAmount` also has defensive bounds checks to avoid UI-thread crashes or ANRs.
- The success callback now validates and renders before writing the cache. The balance cache is encrypted with a random salt; legacy plaintext caches are discarded, and corrupt or undecryptable caches are cleared instead of blocking startup.
- When a query fails while keeping the previous result, the status badge changes to the neutral "Last result"; it returns to "Available" after the next successful query.
- Hint, secondary, status-label, and button-text colors were darkened to meet WCAG AA (4.5:1 or more for normal text); both ends of the primary button gradient pass with white text.
- Temporary Keystore failures no longer delete the ciphertext immediately. It is cleared only when it is definitely corrupt or its key is permanently invalid, so a later retry remains possible.
- Regression: all 9 classes of malicious responses from the local mock (extreme exponents, overlong currencies, 33 entries, negative amounts, 100,000-digit numbers, and more) were safely rejected while the process stayed alive. A normal response with 32 entries and a 24-digit integer renders. The encrypted cache survives a restart. After a 401 the app shows "Last result".

## Build

Environment: JDK 17, Android SDK Platform 35 (Build-Tools 35.0.0 available), Gradle 8.10.2 (with Gradle Wrapper).

```powershell
./gradlew assembleRelease
```

- Signing configuration is in `signing/keystore.properties`, and the JKS is in `signing/apibalance-release.jks` (local self-signed only). Keep `signing/` to install later versions as updates; do not share it publicly. `.gitignore` excludes that directory.
- The Gradle Wrapper downloads Gradle 8.10.2 from the Tencent mirror and verifies the official SHA-256; `gradlew.bat --version` was verified locally.
- AGP may reject a project path that contains Chinese characters; `android.overridePathCheck=true` is set. The actual local build was run from an English-only path. If you encounter resource-path issues, copy the project to an English-only path.
- Debug variant: `./gradlew assembleDebug`, package `com.apibalance.app.debug`, balance URL `http://127.0.0.1:8787/user/balance`, and usage endpoints `http://127.0.0.1:8787/api/v0/...`.
- The local mock covers both balance and platform usage:

```powershell
java tools/MockBalanceServer.java
adb reverse tcp:8787 tcp:8787
```

  Debug API key: `sk-test-valid-123456`; debug platform usage token: `user-token-test-1234567890`. For local debugging only. Release builds are fixed to `https://api.deepseek.com/user/balance` and `https://platform.deepseek.com/api/v0/...`.

## Main files

- [MainActivity.java](app/src/main/java/com/apibalance/app/MainActivity.java)
- [activity_main.xml](app/src/main/res/layout/activity_main.xml)
- [Chinese strings.xml](app/src/main/res/values/strings.xml)
- [English strings.xml](app/src/main/res/values-en/strings.xml)
- [AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- [app/build.gradle](app/build.gradle)
- [Local mock: MockBalanceServer.java](tools/MockBalanceServer.java)
- [Documentation index](docs/README.md)
- [1.1.0 stress test report](docs/1.1.0-stress-report.md)

## Open-source license and attribution

This project is fully open source under the [MIT License](LICENSE): the source code, build scripts, APKs, and documentation are all available, and personal use, modification, redistribution, and commercial use are permitted. When redistributing or distributing, keep the original copyright notice and MIT license text, and credit the source:

- Author / copyright: `yunjianxi114514`
- Project: https://github.com/yunjianxi114514/ApiBalance
- Full license: [LICENSE](LICENSE); attribution and trademark notice: [NOTICE](NOTICE)

This repository does not include the APK release signing key, its password, or other local signing material; those materials are not part of the open-source release. DeepSeek and related names are trademarks of their respective owners, and this project is not an official DeepSeek application.
