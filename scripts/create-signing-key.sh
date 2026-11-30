#!/usr/bin/env bash
set -euo pipefail
umask 077
if [[ "${1:-}" != "" && "${1:-}" != "--upload" ]]; then
    echo "用法：bash scripts/create-signing-key.sh [--upload]" >&2; exit 2
fi
if [[ "${1:-}" == "--upload" ]]; then
    command -v gh >/dev/null || { echo '缺少 GitHub CLI，请先安装 gh 并执行 gh auth login。' >&2; exit 1; }
    gh auth status >/dev/null 2>&1 || { echo '请先执行 gh auth login，再重新运行本命令。' >&2; exit 1; }
    secret_names=$(gh secret list --repo prowler233/practice-zi --json name --jq '.[].name')
    if [[ "$secret_names" == *YIBI_DEBUG_KEYSTORE_BASE64* ]]; then
        echo '仓库已配置固定签名，保留原 Secret，不生成或替换密钥。'
        gh workflow run build.yml --repo prowler233/practice-zi
        echo '已触发构建；请继续保存原来的密钥备份。'
        exit 0
    fi
fi
command -v keytool >/dev/null || { echo '缺少 keytool，请先安装 JDK 17：sudo apt install openjdk-17-jdk-headless' >&2; exit 1; }
key_dir="${YIBI_SIGNING_DIR:-$HOME/.local/share/yibi-signing}"
mkdir -p "$key_dir"
key_file="$key_dir/debug.keystore"
if [[ -e "$key_file" ]]; then
    echo "复用已有密钥：$key_file（不会重新生成）"
else
    keytool -genkeypair -noprompt -keystore "$key_file" -storetype JKS \
        -storepass android -keypass android -alias androiddebugkey \
        -keyalg RSA -keysize 3072 -validity 10000 \
        -dname 'CN=YiBi Personal, O=YiBi, C=CN'
    echo "已生成固定密钥：$key_file"
fi
keytool -list -keystore "$key_file" -storepass android -alias androiddebugkey >/dev/null
base64 < "$key_file" | tr -d '\r\n' > "$key_dir/debug.keystore.base64"
chmod 600 "$key_file" "$key_dir/debug.keystore.base64"
echo "密钥文本已保存：$key_dir/debug.keystore.base64"
echo '请备份整个密钥目录；不要把密钥提交到 Git。'
echo '在 GitHub 仓库 Settings → Secrets and variables → Actions 中新增：'
echo '名称：YIBI_DEBUG_KEYSTORE_BASE64'
echo "值：$key_dir/debug.keystore.base64 文件的全部内容（不要发到聊天中）"
echo '如果已登录 GitHub CLI，也可运行：'
printf 'gh secret set YIBI_DEBUG_KEYSTORE_BASE64 --repo prowler233/practice-zi < %q\n' "$key_dir/debug.keystore.base64"

if [[ "${1:-}" == "--upload" ]]; then
    gh secret set YIBI_DEBUG_KEYSTORE_BASE64 --repo prowler233/practice-zi < "$key_dir/debug.keystore.base64"
    echo '固定密钥已保存到 GitHub Actions Secret。后续执行本脚本会复用同一密钥。'
    echo '请保留并备份本机密钥目录。现在触发一次 APK 构建：'
    gh workflow run build.yml --repo prowler233/practice-zi
    echo '已触发固定签名构建；在 GitHub Actions 下载 yibi-android-apk-fixed。'
fi
