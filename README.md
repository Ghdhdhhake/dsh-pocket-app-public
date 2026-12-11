# DSH Pocket App

本项目基于 [dsh-pocket](https://github.com/shaobeichen/dsh-pocket) 二次开发，将电脑上的 DSH 网页封装为 Android App，并补充触屏布局和 Liquid Glass 样式。

Android 版二次开发与维护由 [@Ghdhdhhake](https://github.com/Ghdhdhhake) 负责。

> **基础功能足够日常使用。** 发送消息、查看回复和切换会话等常规操作可以直接使用。许多桌面插件还没有适配手机，装上后可能显示不全或无法操作，需要使用者自行适配。嫌麻烦就跳过这些额外插件。

Android 安装包与源码下载见 [GitHub Releases](https://github.com/Ghdhdhhake/dsh-pocket-app-public/releases)。

## 功能

- WebView 访问 DSH，支持 Cookie、文件选择及同源导航。
- 原生摄像头扫码更新电脑地址，也可手动填写。
- 沉浸全屏；单层会话标题栏；统一工具菜单。
- 页面工具和底部状态信息按需展开。
- 玻璃鲸鱼启动图标。网页原有的新对话鲸鱼动画未删除。

## 首次连接

1. 打开电脑上的 DeepSeek Harness 桌面版，安装 [dsh-pocket 插件](https://github.com/shaobeichen/dsh-pocket#-怎么用)。
2. 在电脑打开「设置 → 手机访问」，开启「局域网访问」和「局域网访问密码」。
3. 让手机和电脑连同一 Wi-Fi，在 App 点「扫描手机访问二维码」，扫描电脑页面上的二维码。
4. 在电脑端点「局域网访问密码」旁的「显示」，把密码输入手机上的密码页，再点「进入」。

换 Wi-Fi 后，可在 App 的工具菜单重新扫描电脑上的二维码。

## 当前使用的 DSH 插件

以下是目前电脑端配置中的插件。该清单用于说明开发和试用环境，插件在手机上的适配程度各不相同。

- 手机访问与桌面交互：`dsh-pocket`、`dsh-better-sidebar`、`dsh-computer-use-win`、`dsh-handoff-session`、`dsh-reveal-in-explorer`、`dsh-windows-notification`、`meow-smooth`
- 会话与内容：`@michengai/dsh-archive-manager`、`@michengai/dsh-skills-manager`、`@nanmicoder/dsh-agent-teams`、`billion-context`、`dsh-context`、`dsh-free-search`、`dsh-image-gen`、`dsh-mnemon`、`dsh-obsidian`
- 维护与管理：`@liustack/modlens`、`cc-safety-net`、`dsh-cost-meter`、`dsh-git-rollback`、`dsh-ops`、`dsh-permission-rules`、`dsh-purge`、`dsh-region`、`dsh-repair`、`dshmarket`

## Windows 构建

依赖：PowerShell、JDK（已用 Android Studio JBR 验证）、Android SDK Build Tools 36.0.0、SDK Platform 37。最低 Android 8.0/API 26，目标 API 35。

设置 `JAVA_HOME`、`ANDROID_SDK_ROOT`（或 `ANDROID_HOME`）和 `POCKET_STORE_PASSWORD`。也可在根目录创建被 Git 忽略的 `local-build.ps1` 来设置这些环境变量。

```powershell
.\build.ps1
```

输出 `DSH-Pocket.apk`。ZXing 3.5.3 已随项目提供，构建会核对 SHA-256，无需 Gradle。

### 签名

`signing.p12`、`local-build.ps1`、APK 和 `build/` 不进入 Git。脚本会使用已有的本地签名文件，或在首次构建时生成。覆盖安装需要与手机上已安装版本使用相同的签名。请单独备份签名文件和密码。

## 验证

```powershell
.\test.ps1
```

二维码测试覆盖四个旋转方向、空帧、截断帧、端口规则、HTTPS/IPv6，以及无效地址拒绝。可用 `-QrImage` 传入内容为 `http://192.0.2.10:3081` 的测试二维码图片。默认由测试生成二维码。

界面修改后还需在手机验证：侧边栏、标题对齐、工具展开/收起、全屏、键盘、扫码与地址更新。布局 CSS 仅在 App 内加载，不修改电脑端网页。DSH 网页结构升级后可能需要同步调整选择器。

## 项目结构

- `src/local/pocket/webapp/`：原生页面、二维码解码、地址校验。
- `assets/pocket-mobile.css`：手机网页布局适配。
- `res/`、`artwork/`：Android 图标与母版。
- `tests/`：Java 测试。
- `docs/CHANGELOG.md`：版本记录。

## 后续开发

以本仓库为唯一开发源。开始修改前执行 `git status` 与 `git pull --ff-only`；按任务创建分支，修改后构建、测试并提交。发布时递增 `AndroidManifest.xml` 的 `versionCode` 和 `versionName`，确认效果后创建版本标签。不要再从旧目录直接修改后覆盖本仓库。

上游项目采用 [GPL-2.0 许可证](https://github.com/shaobeichen/dsh-pocket/blob/main/LICENSE)。本仓库的 Android 封装暂未单独声明开源许可证。第三方依赖许可见 `assets/ZXing-LICENSE.txt` 和 `assets/THIRD-PARTY-NOTICES.txt`。
