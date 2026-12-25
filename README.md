# API 余额与用量

简体中文 | [English](README.en.md)

一个原生 Android 小工具：填入 DeepSeek API Key 查询余额；可选连接平台用量，查看与官网“用量信息”对应的消费金额、API 请求次数、Tokens 和按调用类型明细。支持中文 / English 一键切换。无第三方 SDK，只使用 Android framework。

![中文界面](screenshots/success.png)

![用量信息](screenshots/usage-zh.png)

![English UI](screenshots/english.png)

> 截图使用本地 mock 的演示数据，不是任何真实账户的数据。

## 安装与使用

- 安装包：[dist/ApiBalance-1.1.0.apk](dist/ApiBalance-1.1.0.apk)，版本 `1.1.0`（versionCode `3`），要求 Android 6.0（API 23）及以上。旧版 1.0.0 / 1.0.1 仍保留用于对照。
- 首次打开：点“没有密钥？去 DeepSeek 开放平台获取”，或到 [DeepSeek 开放平台](https://platform.deepseek.com/api_keys) 创建 API Key，粘贴后点“保存并查询”。
- 余额显示：是否可调用、总可用余额、充值余额、赠送余额、更新时间。以后打开或点“刷新余额”会重新查询。
- 右上角 `EN` / `中文` 按钮立即切换整页语言（包括错误提示、状态标签和日期格式），选择会保存在本机；重启应用后保持。
- “用量信息”默认显示“近 30 天”，可切换今天、昨天、近 7 天、近 30 天、本月、上月；显示累计消费金额、所选期间消费金额、API 请求次数、Tokens，以及按调用类型（模型 / 工具调用）的请求数和 Tokens 明细。
- 页面底部有“打开官方用量页”，可直接前往官网 `https://platform.deepseek.com/usage` 查看看板、筛选和导出。

### 连接平台用量

普通 `sk-` API Key 只能查余额，**不能**读取官网用量。DeepSeek 目前没有公开的 usage API；本应用读取的是官网用量页本身使用的平台接口，因此需要网页登录态里的 `userToken`。

1. 在电脑浏览器打开 [platform.deepseek.com/usage](https://platform.deepseek.com/usage) 并登录。
2. 按 F12 打开开发者工具，切到 Console（控制台）。
3. 执行并复制输出（一个长字符串）：

   ```javascript
   JSON.parse(localStorage.getItem("userToken")).value
   ```

4. 回到应用，在“平台用量访问令牌（可选）”处粘贴，点“保存并查询用量”。应用内“如何获取令牌？”可查看同样步骤，并可一键复制获取命令。
5. 需要更换时直接粘贴新令牌；不再使用时点“断开用量”并确认。

**令牌安全**：`userToken` 等同于网页登录凭证，请勿截图、分享或提交到仓库。应用用独立的 AndroidKeyStore AES-256-GCM 密钥加密保存它，不写日志，只发送到 `platform.deepseek.com` 的用量接口；不会发送给任何第三方。点“断开用量”会同时删除已保存的平台令牌和当前用量数据；API Key 与余额不受影响。截图里不包含真实令牌。

**限制**：用量为账户级汇总（全部项目 / 全部 API Key），没有官网的按项目/API Key 筛选、导出和完整图表；这些可点“打开官方用量页”使用官网。平台接口不是官方承诺的公开 API，可能变动或失效；届时余额查询仍可用，应用会给出错误提示。时间固定按 GMT+8 统计，数据可能有 5 分钟延迟；平台接口不可用时，累计消费行会隐藏。

## 行为与安全

- 余额接口：`GET https://api.deepseek.com/user/balance`，`Authorization: Bearer <API Key>`；响应字段 `is_available`、`balance_infos`。参考 [DeepSeek API 文档](https://api-docs.deepseek.com/api/get-user-balance/)。
- 用量接口（平台网页接口，非公开 API）：`/api/v0/usage/by_api_key/amount`、`/api/v0/usage/by_api_key/cost`、`/api/v0/users/get_user_summary`，以 `Authorization: Bearer <userToken>` 请求。应用只聚合展示，不使用响应里的 API Key 名称等无关信息。
- 只读查询，不调用模型、不消耗模型 tokens；不经过第三方服务器。用量接口本身按平台规则读取已有用量，不会发起模型请求。
- 只申请 `android.permission.INTERNET`；没有自启动、后台服务、Receiver、Widget、存储权限或第三方 SDK。
- API Key 与平台令牌分别用 AndroidKeystore 的 AES-256-GCM 加密后保存在应用私有存储；禁止系统备份与明文 HTTP；关闭重定向；不写入日志。
- 余额缓存同样使用 AES-256-GCM 加密保存在应用私有存储，缓存索引使用随机盐；更换/清除 API Key 时清除余额缓存。用量结果只保存在当前界面内存中，不写入磁盘缓存。
- Release 与 Debug 分开：Debug 的余额与用量接口都指向本地 mock；Release 固定连接官方 HTTPS 端点。
- 非 DeepSeek 官方应用。

## 1.1.0 新增与验证记录

- 新增“用量信息”卡：期间切换、累计消费/消费金额/API 请求次数/Tokens 汇总、按调用类型明细；包含平台用量令牌的保存、查询、帮助、失效提示、断开流程。
- 中英文全部资源化：`values/` 为中文、`values-en/` 为英文；顶部语言按钮即时切换并持久化，系统默认语言非中文时首次启动为英文。
- MuMu 15（Android 15）Debug + 本地 mock 验证：
  - 中文 → English → 中文切换；重启后语言保持；切换后当前余额与用量数据正常重载，页面回到顶部。
  - 保存 API Key 后余额显示 `¥ 88.88`、状态“可调用”；余额缓存跨重启恢复。
  - 用量返回 `¥ 1.68`、`1,234` 次请求、`5,678,901` Tokens、累计 `¥ 12.84`，按调用类型为 `deepseek-flash` 1,200 次、`tool-search` 30 次、`tool-fetch` 4 次；`function_series` 的 `FUNCTION_CALL` 已计入总请求数。
  - 选择“近 7 天”后请求参数从近 30 天窗口变为 7 天窗口，`tz=28800`；mock 记录了正确的 `start/end`。
  - 空令牌、过短令牌给出校验提示；无效令牌保存后显示“平台令牌无效或已失效，请重新获取。”且进程存活、旧用量保留。
  - “断开用量”确认后清空平台令牌和用量显示，API Key 与余额保留；`secure_credentials.xml` 中只保留 `api_key` 密文。
  - Debug 私有存储中 `api_key`、`usage_token` 均为 Base64 密文，不含测试令牌明文；余额缓存也不含明文 JSON。
- 最终 Release 冒烟（真实地址 + 假令牌）：平台拒绝无效令牌，应用正确显示英文/中文错误；未使用真实个人令牌或真实账户数据。Release APK 已清空测试数据。
- Release 签名校验通过（v1 + v2）；release 清单只含 `INTERNET`、`usesCleartextTraffic=false`、`allowBackup=false`，只导出 `MainActivity`。
- 1.1.0 文件 SHA-256：`b5e0d7b8b870ba6368662b3391040409d23044561c1ff649283ca3f2bd656f74`。

![错误状态（保留旧结果）](screenshots/error.png)

## 1.0.1 修复（保留记录）

- 金额只接受 1–24 位整数和最多 12 位小数，拒绝指数写法、负数和超长数字；余额列表最多 32 条，货币代码仅允许 2–8 位字母；再对 `formatAmount` 加防御性边界检查，避免 UI 线程崩溃或 ANR。
- 成功回调改为先校验并渲染、再写缓存；余额缓存加密且带随机盐；旧版明文缓存会被丢弃；损坏或不可解密的缓存会被清除，不再阻塞启动。
- 查询失败但保留上次结果时，状态标签改为中性的“上次结果”，下次成功后恢复“可调用”。
- 加深提示、次要文字、状态标签和按钮文字颜色，全部达到 WCAG AA 普通文字 4.5:1 以上；主按钮渐变两端白字均通过。
- Keystore 暂时不可用时不立即删除密文，只有确定密文损坏/密钥永久失效时才清理；下次仍可重试。
- 回归：本地 mock 的 9 类恶意响应（极端指数、超长货币、33 条记录、负金额、10 万位数字等）全部被安全拒绝且进程存活；32 条记录和 24 位整数正常响应可渲染；加密缓存可跨重启恢复；401 后显示“上次结果”。

## 构建

环境：JDK 17、Android SDK Platform 35（Build-Tools 35.0.0 可用）、Gradle 8.10.2（已带 Gradle Wrapper）。

```powershell
./gradlew assembleRelease
```

- 签名配置在 `signing/keystore.properties`，JKS 在 `signing/apibalance-release.jks`（仅本机自签）。请保留 `signing/` 才能覆盖安装后续版本；不要公开分享。`.gitignore` 排除了该目录。
- Gradle Wrapper 从腾讯镜像下载 Gradle 8.10.2，并校验官方 SHA-256；本机已验证 `gradlew.bat --version` 可正常运行。
- 项目目录含中文时 AGP 可能拒绝构建，已设置 `android.overridePathCheck=true`；本机实际在纯英文副本中构建，如遇资源路径问题请把项目复制到纯英文路径。
- Debug 变体：`./gradlew assembleDebug`，包名 `com.apibalance.app.debug`，余额请求 `http://127.0.0.1:8787/user/balance`，用量接口 `http://127.0.0.1:8787/api/v0/...`。
- 本地 mock 同时覆盖余额与平台用量：

```powershell
java tools/MockBalanceServer.java
adb reverse tcp:8787 tcp:8787
```

  调试 API Key：`sk-test-valid-123456`；调试平台用量令牌：`user-token-test-1234567890`。只能用于本地调试。Release 构建固定连接 `https://api.deepseek.com/user/balance` 与 `https://platform.deepseek.com/api/v0/...`。

## 主要文件

- [MainActivity.java](app/src/main/java/com/apibalance/app/MainActivity.java)
- [activity_main.xml](app/src/main/res/layout/activity_main.xml)
- [中文 strings.xml](app/src/main/res/values/strings.xml)
- [English strings.xml](app/src/main/res/values-en/strings.xml)
- [AndroidManifest.xml](app/src/main/AndroidManifest.xml)
- [app/build.gradle](app/build.gradle)
- [本地 mock：MockBalanceServer.java](tools/MockBalanceServer.java)
- [文档索引](docs/README.md)
- [1.1.0 暴力测试报告](docs/1.1.0-stress-report.md)

## 开源许可与出处

本项目采用 [MIT License](LICENSE) 全面开源：源码、构建脚本、APK 与文档均可查看，允许个人使用、修改、再发布和商业使用。再发布或分发时请保留原始版权声明和 MIT 许可文本，并注明出处：

- 作者 / 版权：`yunjianxi114514`
- 项目：https://github.com/yunjianxi114514/ApiBalance
- 许可全文：[LICENSE](LICENSE)，出处与商标说明：[NOTICE](NOTICE)

本仓库不包含 APK 发布签名私钥、口令或其他本地签名材料；这些材料不属于开源范围。DeepSeek 及相关名称归其权利人所有，本项目不是 DeepSeek 官方应用。
