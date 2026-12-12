# 参与贡献

## 反馈问题

常规问题使用 [问题反馈模板](.github/ISSUE_TEMPLATE/bug_report.yml)。监听断连、微信或 QQ 解析异常和厂商保活问题使用 [国产 ROM 适配模板](.github/ISSUE_TEMPLATE/rom_adaptation.yml)。附上设备、系统及 App 版本和最短复现步骤。可从「设置 → 诊断与演示」复制脱敏诊断。提交前检查内容，公开反馈使用模拟数据和脱敏截图。

## 开发与验证

1. Fork 仓库并从默认分支创建开发分支。使用 JDK 17、Android SDK 35 和 Build Tools 35.0.0。
2. 保持修改围绕一个问题，并沿用工程中的 Compose、Room 和 WorkManager 结构。涉及 Room 表结构时，提交迁移和生成的 Room schema。
3. 本地运行以下命令。Windows 使用同名的 `gradlew.bat`。

```bash
chmod +x gradlew
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

4. 用模拟消息验证流程。涉及通知监听、定时任务或 R8 规则时，在真机或模拟器安装实际构建的 APK，记录已验证的机型和行为。
5. 发起 Pull Request，说明复现方式、改动效果及测试结果。界面改动可附上深色和浅色截图。

本地提交源代码、测试、必要的资源与配置。签名文件、配置密钥、API Key、真实消息和构建产物应保存在仓库外或被忽略。发布签名和 GitHub Secrets 的配置见 [README](README.md)。

## 回退单个功能

先在干净的工作区切到 `main` 并同步远端，用 `git log --oneline` 找到对应的功能提交。以回退自动更新为例。

```bash
git switch main
git pull --ff-only
git revert 187bb7d
```

确认构建和测试通过后，执行 `git push origin main`。回退会新增一条提交，保留原有历史。
