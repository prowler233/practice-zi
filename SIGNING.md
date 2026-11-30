# 固定签名与已有笔迹迁移

## 当前限制

最初的 APK 使用 GitHub 临时构建机自动生成的调试密钥。旧密钥没有被保存，不能从 APK 的公开证书恢复私钥。新建固定密钥不会让新版直接兼容这个旧 APK。**已有笔迹时先备份，备份验证前不要卸载、清除数据或尝试换签名。**

代码仍使用原来的 `com.yibi.practice` 包名、笔迹格式与私有存储位置。固定签名使用个人调试密钥，保留调试能力以便通过 USB 迁移旧数据。它不适用于正式应用商店发布。

## 1. 先备份已有字帖和笔迹

在运行 ADB 的电脑上，通过 USB 连接平板，开启开发者选项和 USB 调试，并在平板上允许此电脑。WSL 必须能看到 USB 设备；否则在 Windows 的 Git Bash 中使用 Windows ADB，或完成 WSL USB 转接。不要因 `adb devices` 为空而卸载应用。

在仓库根目录执行：

```bash
adb devices
bash scripts/backup-data.sh
```

脚本先验证 `run-as` 可用，再通过 Home 让应用保存，停止应用以获取一致归档，备份整个 `files/` 和 `shared_prefs/`。其中包括每页笔迹、导入的 TXT/PDF/图片字帖、自定义字体与设置。默认保存到 `~/yibi-backups/`，同时生成 SHA-256 校验文件。它不会卸载应用，也不会删除应用数据。

脚本会读取归档、校验 JSON，并报告笔迹页数和笔数。请确认数量符合实际，并另外复制备份到安全位置。**归档读取检查通过不等于已完成真机恢复验证；迁移前保留旧应用和旧 APK。** App 中的 PNG 导出仅为图片，不能替代可恢复的完整备份。

## 2. 在自己的电脑上生成一次固定密钥

需要 JDK 的 `keytool`。Ubuntu/WSL 缺少时可先安装 `openjdk-17-jdk-headless`。

```bash
bash scripts/create-signing-key.sh --upload
```

`--upload` 需要已安装并登录 GitHub CLI（`gh auth login`）。它会生成或复用密钥，保存到仓库的 Actions Secret，然后触发构建。仅生成文件、不上传时，省略 `--upload`。

默认目录：`~/.local/share/yibi-signing/`。脚本遇到已有密钥会复用，不会覆盖。请备份整个目录，不要提交到 Git，也不要在聊天中发送密钥内容。此为 Android 标准调试签名格式，密码与别名采用调试构建约定；真正用于更新身份的是随机生成的私钥，必须保密和长期保存。

## 3. 将密钥保存到 GitHub Actions Secret

打开仓库 Settings → Secrets and variables → Actions → New repository secret：

- Name：`YIBI_DEBUG_KEYSTORE_BASE64`
- Secret：上述目录中 `debug.keystore.base64` 文件的全部内容

如果电脑已登录 GitHub CLI，也可以运行：

```bash
gh secret set YIBI_DEBUG_KEYSTORE_BASE64 --repo prowler233/practice-zi < ~/.local/share/yibi-signing/debug.keystore.base64
```

GitHub 连接器不能直接创建 Secrets；密钥必须由你通过 GitHub 设置页或已授权的本机 CLI 保存。无需把密钥交给聊天。

之后手动运行 Build Android APK，或推送代码触发。构建产物名称固定为 `yibi-android-apk-fixed`。未配置密钥时会在编译检查后明确失败，不再生成临时签名 APK。

每次构建先恢复同一密钥，再构建 APK，并比较 APK 证书与密钥证书的 SHA-256。构建编号用作递增 versionCode，版本名为 1.0.构建编号。包内旁附 `app-debug.apk.signing.txt`，可比较两次 fixed 构建的证书摘要是否完全相同。以后保留相同 Secret、包名以及兼容的数据格式，使用新版 fixed APK 覆盖安装。

## 4. 旧版本的一次性迁移

这一步需要确认第 1 步的备份完整后才能进行。新固定密钥与旧 APK 的临时密钥不同，不能直接覆盖。先保留原始备份和旧 APK，再安排安装与数据恢复。本文不自动执行卸载，也不宣称已完成你的平板上的恢复。

新版本安装好并初始化后，在应用停止时，调试构建可以用 ADB 的 `run-as` 将备份恢复到自己的私有目录。具体恢复应在确认设备连接与归档内容后执行。迁移完成并核对字帖、页码、笔迹后，后续同签名更新才无需再次迁移。

## 验证范围

已验证脚本语法、密钥重复执行不会变更证书，以及备份脚本在模拟 ADB 输入下的成功和失败处理。Actions 的临时签名构建需要继续通过原有编译、Lint 和证书一致性检查。固定 Secret 由用户配置后还需执行两次构建比较签名，并在真机验证完整备份与恢复。
