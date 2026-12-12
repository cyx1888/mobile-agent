# NotiRadar

[![Android CI](https://github.com/cyx1888/mobile-agent/actions/workflows/ci.yml/badge.svg)](https://github.com/cyx1888/mobile-agent/actions/workflows/ci.yml)

NotiRadar 是 Android 通知整理工具。v0.2.0 内测版从微信、QQ、钉钉、企业微信及包名含 `mms` 的短信应用接收系统通知，在本机筛选、去重和保存。首页集中查看高优消息、截止事项和跨群日报。项目采用 [Apache-2.0](LICENSE) 开源协议。

## 从 GitHub Releases 安装

1. 打开项目 GitHub 仓库的 **Releases**，选择已发布的版本。
2. 在 **Assets** 下载对应版本的 `NotiRadar-v<版本号>.apk`，传到 Android 8.0 或以上的手机并打开。若系统提示，请允许当前安装来源安装应用。
3. 启动 App 并按引导授权。后续覆盖升级需要使用同一签名。如果手机装有其他证书签名的测试包，切换版本前先导出需要保留的日报，卸载旧包会删除其本地数据。

## 检查更新

应用进入前台时每 24 小时最多自动查询一次 GitHub 最新正式发布，也可在「设置 → 应用更新」点「检查更新」。请求仅查询公开版本信息。发现更高版本及对应安装包后，点「下载更新」在浏览器下载 APK，再打开文件确认安装。

正式版匹配 `NotiRadar-v<版本号>.apk`。独立验收版需要发布者在同一 Release 附加使用原验收签名构建的 `NotiRadar-v<版本号>-preview.apk`。发布时同步递增 versionCode，使版本标签与 versionName 一致。

## 首次 10 秒体验

打开「设置」，滚动到「诊断与演示」，点击「注入模拟高校群消息」。返回首页即可看到有效消息、拦截计数和高优通知。已配置模型时，继续点「立即生成简报」，再打开生成的 DDL 卡片试用日历。生成速度取决于网络和模型响应。

## 快速上手

1. 安装 APK，按引导开启通知使用权。Android 13 及以上的侧载设备如果开关置灰，先去应用详情，打开右上角菜单并选择「允许受限设置」。
2. 按需开启前台值守，并允许显示值守通知。引导页也会检查电池优化状态，并按机型提供自启动和后台加锁步骤。值守可从设置页或状态通知关闭。
3. 从「设置」打开「API配置与定时提炼」，选择 DeepSeek、通义千问或智谱模板，也可填写自定义 Base URL、模型名称和 API Key。「测试连通性」会向当前接口发送一条固定短消息。点底部「保存设置」或返回时选择「保存并退出」。
4. 保存设置后，在首页点「立即生成简报」。提炼默认安排在本地时间 12:30、18:30、22:30，每个时段可单独关闭或调整。实际执行时间受网络与系统调度影响。未总结消息按批处理，空批次跳过模型调用。自动生成成功后会通过「日报生成提醒」渠道通知，声音可在系统设置中调整。
5. DDL 卡片支持查看原文、完成、忽略和加入日历。在日历编辑页核对并保存。日历应用未返回保存结果时，NotiRadar 会询问是否已保存。截止时间待确认的事项会预填下一整点起始的半小时，可在日历中修改。

API Key 由 Android Keystore 中的 AES-GCM 密钥加密，DataStore 保存密文。更换接口时需填写新接口的密钥。模型调用只发送筛选后的通知，三个预设使用 HTTPS。自建 HTTP 接口会以明文传输请求。

验证码、敏感密码和黑名单消息优先拦截。命中 VIP 发送人、VIP 关键词或提及标记的消息可以通过普通降噪规则。可在设置中管理三类规则，按不区分大小写的子串匹配。升级时保留已有通知，提炼前会再次筛查旧记录。

在「设置 → 使用统计」查看已保存简报的累计输入、输出 Token 和总量。

简报入库前会核查 DDL 与高优指令的同群原文，允许空格、常见标点、大小写和全半角差异。找不到证据时，只跳过对应条目。日报、保留的 DDL、Token 用量和原始通知的批次归属在同一事务保存。

## 内测数据与诊断

- 日报卡片可以复制 Markdown 或打开系统分享。复制与分享只包含日报正文和标题时间。
- 「历史消息搜索」可按正文关键词、群名或发送人查找最近的匹配记录。
- 设置中可选保留原始通知 7 天、30 天或永久，默认 30 天。过期清理仅删除原始通知，日报和 DDL 可继续查看。确认清空历史会同时删除日报和 DDL、清零相关统计，并保留 API 配置和 VIP 规则。
- 设置底部「诊断与演示」可注入 10 条模拟消息并检查实际保存和拦截数量。在首页生成简报后，可继续验证任务溯源和日历交接。复制诊断会提供设备、通知权限、连接状态和最近 3 条通知的字段结构，群名、发送人和正文会被替换为脱敏占位。

## 高校内测反馈

完整的模拟消息测试、厂商保活验收和反馈步骤见 [高校内测手册](docs/TESTING_GUIDE.md)。

在仓库的 **Issues → New issue** 选择「问题反馈」或「国产 ROM 适配」。附上 App 版本、Android 和 ROM 版本、手机厂商型号、复现步骤，以及设置中「复制脱敏诊断信息」的输出。反馈通知漏收时，注明微信或 QQ 的原通知是否曾出现在系统通知栏。更多协作说明见 [CONTRIBUTING.md](CONTRIBUTING.md)，版本变更见 [CHANGELOG.md](CHANGELOG.md)。

## 架构

```mermaid
flowchart TD
    System["系统通知"] --> Listener["通知监听服务"]
    Listener --> Filter["规则降噪、隐私筛查与去重"]
    Filter --> Room["Room 通知、简报、DDL、VIP 规则"]
    Filter --> Preferences["DataStore 当日拦截与设置"]
    Settings["API配置与定时提炼"] --> Preferences
    Settings --> Key["Android Keystore"]
    Work["WorkManager 定时或手动提炼"] --> Room
    Work --> AI["用户配置的模型接口"]
    AI --> Verify["校验结构与原文引用"]
    Verify --> Room
    Room --> Home["Compose 首页"]
    Home --> Calendar["系统日历编辑页"]
    Room --> Foreground["静音前台值守通知"]
    Preferences --> Foreground
    Watch["WorkManager 周期巡检"] --> Listener
```

## 微信重要群静音配置

1. 在微信打开需要关注的群，进入右上角聊天详情，关闭该群「消息免打扰」。
2. 在手机系统的微信通知设置中保留「允许通知」，把对应消息渠道设为静音，或按机型关闭铃声和横幅。
3. 从另一台设备发送普通群消息，在 NotiRadar 的「设置 → 历史消息搜索」查看。可按群决定是否采用此配置。

## 构建与测试

准备 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。使用 Android Studio 打开此目录，或在命令行设置 `JAVA_HOME` 和 `ANDROID_HOME`。

```bash
chmod +x gradlew
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

Windows 使用 PowerShell。

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
```

首次构建会下载 Gradle、项目依赖和 Robolectric 的 Android 运行库。产物分别位于 `app/build/outputs/apk/debug/app-debug.apk` 和 `app/build/outputs/apk/release/app-release.apk`。Release 启用 R8 和资源收缩，映射文件位于 `app/build/outputs/mapping/release/mapping.txt`。

若 Windows 在含中文的项目路径下报告测试类 `ClassNotFoundException`，可从项目目录临时映射一个空闲盘符，再通过该盘符运行同一命令。

```powershell
subst R: (Get-Location).Path
if ($LASTEXITCODE -ne 0) { throw '请改用空闲盘符。' }
Push-Location R:\
try {
    .\gradlew.bat testDebugUnitTest assembleDebug assembleRelease
} finally {
    Pop-Location
    subst R: /d
}
```

## 签名与自动发布

本地无签名配置时，Release 使用 Debug 签名，便于验证 R8 产物。正式分发使用固定的发布密钥。

本地构建可在项目根目录创建已被 Git 忽略的 `keystore.properties`。相对路径按项目根目录解析，Windows 路径可使用正斜杠。

```properties
storeFile=/path/to/notiradar-release.keystore
storePassword=替换为密钥库密码
keyAlias=替换为签名别名
keyPassword=替换为签名条目密码
```

也可提供 `KEYSTORE_PATH`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 四个环境变量。环境变量优先使用整组配置。配置缺项时构建会报出缺少的字段。

GitHub 仓库的 **Settings → Secrets and variables → Actions** 需要配置以下 Secrets。

| Secret | 内容 |
| --- | --- |
| `KEYSTORE_BASE64` | 发布密钥库文件的完整 Base64 文本 |
| `KEYSTORE_PASSWORD` | 密钥库密码 |
| `KEY_ALIAS` | 签名条目别名 |
| `KEY_PASSWORD` | 签名条目密码 |

签名工作流在运行器临时目录解码密钥库并设置 `KEYSTORE_PATH`。GitHub 提供发布所需的 `GITHUB_TOKEN`，工作流的发布任务声明了 `contents: write`。推送 `v0.2.0` 等 `v*` 标签后，工作流会运行测试、校验 Release APK 签名，并将安装包附到对应 GitHub Release。任一签名 Secret 缺失时，标签构建会在发布前报错。

## 真机验收

- Android 13、14 和 15 上完成通知授权与引导，确认前台值守通知静音、计数更新、停止按钮可用。测试撤销后重新授权，以及屏幕关闭或系统回收后的监听重绑。
- 在小米、华为、OPPO、vivo 设备核对自启动和后台加锁提示，测试微信重要群静音后及 QQ 普通消息的实际捕获。
- 使用系统日历验证预填字段、保存、取消和未返回保存结果的行为。核对完成、忽略及恢复待办后状态是否保留。
- 使用自己的模型密钥验证连通性、手动提炼和自动时段。核对高优消息、DDL 溯源、批次原始记录及深色和浅色显示。
- 验证自动日报提醒、Markdown 复制和系统分享，试用演示消息并对照脱敏诊断。用内测数据核对历史搜索、保留周期和确认清空后的状态。

## 工程结构

- `domain/` 定义来源、降噪规则、SHA-256 去重键、提示词和模型响应。
- `service/` 处理通知监听、模型调用、提炼事务与 WorkManager 调度。
- `data/` 管理 Room、DataStore、密钥加密和通知入库。
- `ui/` 提供 Material 3 首页、设置、权限向导和日历交接。

## 开源协议与免责声明

本项目以 [Apache-2.0](LICENSE) 发布，按现状提供。NotiRadar 使用 Android 公开的通知监听 API，仅用于整理本人设备已经收到的通知。捕获与保活受来源应用、系统和机型限制。AI 简报和截止时间可能理解有误，请以课程、实验或实习群的原始通知为准。启用提炼后，筛选后的通知会发送给用户选择的模型服务商，其处理方式和计费以服务商条款为准。
