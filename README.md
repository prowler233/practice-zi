# 一笔 · Galaxy Tab S10 FE 原生练字

这是 Android 原生工程（Java + Android Canvas/View；不使用 WebView、无需第三方运行库），适配 Android 8.0 及以上，针对 S Pen 的输入类型、历史采样与压感做了处理。安装后的功能不需要网络权限，不要求注册。

## 使用
- 字帖库：基础笔画与结构、现代常用字、现代短句、洛神赋、滕王阁序、前赤壁赋、空白练习纸。古文采用简体排印，不提供注释、赏析；文本未逐字校勘。
- 练习：描红、对照临写、自由写。4×4、6×6、8×8，米字格、田字格、方格、无格线。
- 默认只允许手写笔落墨，手指横滑翻页、双指缩放、放大后单指平移；设置中可开启手指书写。手写过程中忽略其他触点。新安装默认使用等宽笔，已有压感设置会保留；压感可选，S Pen 侧键（系统提供 BUTTON_STYLUS_PRIMARY 时）可切换临时橡皮。
- 导入：主界面「导入」明确区分字帖和字体；QQ 聊天文件下载后，可通过「用其他应用打开／分享 → 一笔」转交本地文件。若 QQ 不提供此入口，将文件另存到 Download 目录后选择。字体按 TTF/OTF 文件内容识别，不依赖聊天文件的 MIME 类型；压缩包和网页会明确提示。
- 字帖格式：粘贴汉字，TXT（UTF-8 或 GB18030）、PDF、图片。PDF 由 Android PdfRenderer 本地读取，保留原页面内容并适配画布。加密 PDF、部分图片格式可能不支持。单文件上限 150 MB，TXT 上限 2 MB。每次导入一个文件。
- 自动保存：每本字帖、练习模式、格数、页码分别保存笔迹。撤销、橡皮、重置、笔宽、墨色、范字透明度、PNG 导出。卸载或清除数据会删除本地记录，建议导出重要作品。没有云同步。
- 重新练习：点击「重置」，可选择单格、当前页、当前字帖的全部笔迹、所有字帖的全部笔迹。单格重写先点选格子，再二次确认，只清除格内笔迹，保留跨格笔画的其他部分，并支持撤销。每种范围均需要二次确认；确认按钮短暂禁用以拦截连续误触。仅重置笔迹，保留字帖、导入文件、字体和设置。整本或全部重置成功后回到当前字帖第一页。
- 笔迹真实性：保留实际采样点；不进行轨迹平滑、字形纠正、自动收笔或笔迹美化。手写输入请求即时分发，书写中的笔迹直接绘制，完成后再合入笔迹层。自动保存由后台串行执行，快速切页使用待保存快照避免读回旧笔迹。S Pen 悬停及落笔后短时间抑制手指手势，减小手掌误触。
- 独立设置：每本字帖分别记住字体、模式、格子大小、格线、深浅和范字显示状态。主页只保留我的字帖、设置、笔、橡皮、撤销、重置及翻页。模式、格子、字体、范字显隐和深浅在同一设置面板；笔设置只保留笔宽、仅 S Pen 和压感。导入、导出和管理移入我的字帖。删除重做、墨色选择、全屏和复位缩放入口，减少干扰。自由写默认隐藏范字，可一键显示来对照。
- 字体选择：设置 → 本字帖的范字字体中保留霞鹜文楷，并提供田英章硬笔楷书、方正硬笔楷书、庞中华硬笔楷书的独立导入项，可分别导入 TTF/OTF、保存并切换；未导入时明确标注「待导入」，不冒充其他字体。这三款字体文件未随 APK 附带。也保留自定义字体和系统字体。APK 构建时推荐内置开源霞鹜文楷（非严格的硬笔教学字模），未下载字体时回退到系统字体。可导入更喜欢的现代硬笔楷书字体。请确认字体授权。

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
2. 先按 [SIGNING.md](SIGNING.md) 配置固定签名密钥；未配置时不会生成临时签名 APK。打开 Actions，选择 `Build Android APK`。推送 main/master 后自动运行，也可以点击 Run workflow 手动运行。
3. 成功后在该次运行页面底部 Artifacts 下载 `yibi-android-apk-fixed` 压缩包，解压得到 `app-debug.apk`，传到平板安装。
4. 免费构建额度、网络与仓库权限取决于 GitHub 设置。Actions 会执行单元测试、APK 编译、Android Lint 与签名证书一致性检查。固定签名配置见 [SIGNING.md](SIGNING.md)。

## 目录
- `app/src/main/java/com/yibi/practice/MainActivity.java`：原生界面、手写画布、笔迹保存、导入导出。
- `app/src/main/assets/books.json`：内置练习文本。
- `.github/workflows/build.yml`：构建 APK 的自动化配置。
- `prepare-font.ps1`：Windows 字体准备脚本。

## 当前验证边界
自动构建会验证重置范围选择、待保存页面、残留备份识别、重置写入失败处理，并执行 Android API 编译、Lint 和签名校验。尚未完成 Galaxy Tab S10 FE 真机测试；S Pen 延迟、手掌误触、压感、横竖屏和实际保存恢复仍需在平板验证。没有笔顺动画或 AI 字形打分，也不修改用户的字形。
