# API 余额（ApiBalance）

一个极简、只读的原生 Android 小工具：填入 DeepSeek API Key，查询该账号的 API 余额喵。

![成功状态](screenshots/success.png)

## 下载

- **最新版 1.0.1**：[dist/ApiBalance-1.0.1.apk](dist/ApiBalance-1.0.1.apk)（34,501 字节，Android 6.0 / API 23 及以上）
  - SHA-256：`9f89c3b5cd4a1e80b097502a08845d1ae197db212ca1d46e1d7e32792fddfc04`
- 初版 1.0.0：[dist/ApiBalance-1.0.0.apk](dist/ApiBalance-1.0.0.apk)（33,595 字节，保留作对照）
  - SHA-256：`0a9d258f5b2e20899e2eade8ee5ba53146a2f01956e430232bd128fb397ece92`

APK 已签名；填入你自己的 API Key 后点「保存并查询」即可喵。应用不内置任何真实密钥，不调用模型，不消耗 tokens喵。

## 功能

- 显示可用余额、充值余额、赠送余额、是否可调用及更新时间喵。
- 支持手动刷新余额；重新打开应用时会自动重新查询喵。
- API Key 使用 Android Keystore 的 AES-256-GCM 加密后仅保存在本机，输入框掩码显示喵。
- 支持“清除本机已保存的密钥”，同时清除余额缓存喵。
- 仅联网查询余额，不经过第三方服务器喵。

## 安全与权限

- Manifest 只申请 `android.permission.INTERNET`；没有开机自启、后台服务、Receiver、Widget、存储权限或第三方 SDK喵。
- Release 只连接 `https://api.deepseek.com/user/balance`；`usesCleartextTraffic=false`，关闭重定向，`allowBackup=false`喵。
- 1.0.1 起余额缓存也使用 AndroidKeyStore 的 AES-256-GCM 加密，缓存索引使用随机盐喵。
- Release 签名 v1/v2 校验通过，APK 未包含发布签名keystore/口令喵。

## 1.0.1 修复摘要

- 金额只接受最多 24 位整数和 12 位小数，拒绝指数、负数和超长数字；余额条目最多 32 条，货币代码限 2–8 位字母喵。
- 修复极端指数金额导致的 `ArithmeticException` 崩溃和百万位展开 ANR；改为先校验/渲染、再缓存，旧版明文缓存会被丢弃喵。
- 401 等失败后保留结果时，状态标签显示“上次结果”，不再显示绿色“可调用”喵。
- 加深多处文字和按钮颜色，对比度达到 WCAG AA 普通文字 4.5:1 以上喵。
- 改进 Keystore 瞬时异常处理，瞬时故障不会立即删除已保存密钥喵。

详细内容见 [1.0.1 修复说明](docs/1.0.1-fixes.md) 和 [1.0.0 检测报告](docs/1.0.0-audit.md)喵。

## 仓库结构

```text
app/                  Android 应用源码与资源
dist/                 已签名 APK（1.0.0、1.0.1）
screenshots/          成功/错误状态截图
tools/                本地 mock 余额服务器
docs/                 检测报告、修复说明、开发会话整理、测试证据
gradle/ gradlew*      Gradle Wrapper
```

## 文档

- [开发会话整理](docs/development-session.md)：另一个会话中创建初版 APK 的可见对话与产出
- [1.0.0 检测报告](docs/1.0.0-audit.md)：发现的崩溃、ANR、状态误导、对比度与加固项
- [1.0.1 修复说明](docs/1.0.1-fixes.md)：修复方案、源码位置与回归结果
- [证据索引](docs/evidence/README.md)：截图、回归输出、崩溃堆栈、源码 diff

## 构建

环境：JDK 17、Android SDK Platform 35 + Build-Tools 35.0.0、Gradle 8.10.2（已带 Gradle Wrapper）喵。

```powershell
./gradlew assembleRelease
./gradlew assembleDebug
```

- **签名**：`signing/` 含发布 keystore 和口令，按原项目 README 明确提醒不随仓库上传，`.gitignore` 已排除。仓库中的 APK 为本地已签名成品；重新构建 release 时若不提供签名配置，Gradle 会产出未签名包，无法直接覆盖旧版安装喵。
- Gradle Wrapper 从腾讯镜像下载 Gradle 8.10.2 并校验官方 SHA-256喵。
- 项目目录含中文时 AGP 可能拒绝构建，已设置 `android.overridePathCheck=true`；如遇资源路径问题，可把项目复制到纯 ASCII 路径后构建喵。
- Debug 变体：`./gradlew assembleDebug`，包名 `com.apibalance.app.debug`，请求地址 `http://127.0.0.1:8787/user/balance`喵。
- 重新跑本地 mock：

```powershell
java tools/MockBalanceServer.java
adb reverse tcp:8787 tcp:8787
```

  测试 key：`sk-test-valid-123456`，只能用于本地调试；Release 构建固定连接 `https://api.deepseek.com/user/balance`喵。

## 说明

本项目为非 DeepSeek 官方应用；数据以开放平台为准喵。仓库中未声明开源许可证喵。
目前只支持简中用户喵，后续考虑加入其他语言喵，开源许可预计在英语加入后声明喵。

