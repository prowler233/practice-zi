# 一笔 · Galaxy Tab S10 FE 原生练字

这是 Android 原生工程（Java + Android Canvas/View；不使用 WebView、无需第三方运行库），适配 Android 8.0 及以上，针对 S Pen 的输入类型、历史采样与压感做了处理。安装后的功能不需要网络权限，不要求注册。

## 使用
- 字帖库：基础笔画与结构、现代常用字、现代短句、洛神赋、滕王阁序、前赤壁赋、空白练习纸。古文采用简体排印，不提供注释、赏析；文本未逐字校勘。
- 练习：描红、对照临写、自由写。4×4、6×6、8×8，米字格、田字格、方格、无格线。
- 默认只允许手写笔落墨，手指横滑翻页、双指缩放、放大后单指平移；设置中可开启手指书写。手写过程中忽略其他触点。压感可关闭，S Pen 侧键（系统提供 BUTTON_STYLUS_PRIMARY 时）可切换临时橡皮。
- 导入：粘贴汉字，TXT（UTF-8 或 GB18030）、PDF、图片。PDF 由 Android PdfRenderer 本地读取，保留原页面内容并适配画布。加密 PDF、部分图片格式可能不支持。单文件上限 150 MB，TXT 上限 2 MB。每次导入一个文件。
- 自动保存：每本字帖、练习模式、格数、页码分别保存笔迹。撤销、重做、橡皮、清空、笔宽、墨色、范字透明度、PNG 导出。卸载或清除数据会删除本地记录，建议导出重要作品。没有云同步。
- 设置：导入自有 TTF/OTF 字体。APK 构建时推荐内置开源霞鹜文楷（非严格的硬笔教学字模），未下载字体时回退到系统字体。可导入更喜欢的现代硬笔楷书字体。请确认字体授权。

## 方式一：Windows 上用 Android Studio 构建（推荐）
1. 安装 Android Studio，使用 SDK Manager 安装 Android SDK Platform 35 和 Android SDK Build-Tools 35.0.0。使用 JDK 17（或兼容的 Android Studio 内置 JDK）。
2. 解压工程，先在根目录打开 PowerShell，执行：
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\prepare-font.ps1
   ```
   该脚本从霞鹜文楷官方仓库获取字体和 OFL 许可证。若下载失败，可直接构建，安装后在设置中导入自己的字体。
3. 在 Android Studio 选择 Open，打开含 `settings.gradle` 的工程目录。等待 Gradle 同步。工程使用 AGP 8.7.3、Gradle 8.9。如果 IDE 要求 Gradle 分发版本，请选 8.9。本工程未包含 Gradle Wrapper 的二进制文件；Android Studio 中可以在 Settings > Build, Execution, Deployment > Build Tools > Gradle 配置本机 Gradle 8.9（或使用下方方式二）。
4. 菜单 Build > Build App Bundle(s) / APK(s) > Build APK(s)（不同 IDE 版本菜单文字可能略有变化）。或者使用已安装的 Gradle 8.9：`gradle :app:assembleDebug`。
5. APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。传到三星平板，打开 APK，按系统提示允许该文件来源安装应用。调试 APK 已由 Android 构建工具使用调试签名签名，可侧载，不用于正式商店发布。之后若使用不同签名重新构建，可能无法覆盖安装；不要为解决签名冲突随意卸载含有笔迹的旧版。

## 方式二：GitHub Actions 自动打包（电脑不装 Android Studio）
1. 自己创建一个 GitHub 私有仓库，把解压后的工程内容（包括隐藏的 `.github` 目录）提交到仓库根目录。
2. 打开 Actions，选择 `Build Android APK`。推送 main/master 后自动运行，也可以点击 Run workflow 手动运行。
3. 成功后在该次运行页面底部 Artifacts 下载 `yibi-android-apk` 压缩包，解压得到 `app-debug.apk`，传到平板安装。
4. 免费构建额度、网络与仓库权限取决于 GitHub 设置。未在本环境实际执行 CI，若构建失败需依据 Actions 日志排查。

## 目录
- `app/src/main/java/com/yibi/practice/MainActivity.java`：原生界面、手写画布、笔迹保存、导入导出。
- `app/src/main/assets/books.json`：内置练习文本。
- `.github/workflows/build.yml`：构建 APK 的自动化配置。
- `prepare-font.ps1`：Windows 字体准备脚本。

## 当前验证边界
本环境没有 Android SDK/Gradle，外部依赖下载也不可用。因此仅完成 Java 语法解析、XML/JSON 结构检查，不曾完成 Android API 编译、APK 签名、模拟器或三星平板测试。S Pen 延迟、压感曲线、手掌误触、PDF 分页、横竖屏和保存恢复都应在真机进一步验证。没有现成 APK 随包提供。此版本也没有笔顺动画或 AI 字形打分。
