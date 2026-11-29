#!/usr/bin/env bash
set -euo pipefail
umask 077
for tool in adb python3; do
    command -v "$tool" >/dev/null || { echo "缺少 $tool，请先安装或将其加入 PATH。" >&2; exit 1; }
done
package=com.yibi.practice
adb get-state >/dev/null
# 此版本是可调试 APK，run-as 仅访问一笔自己的私有数据。
adb shell run-as "$package" pwd >/dev/null
# Home 触发 onPause 保存，再停止进程，避免归档时文件仍在变化。
adb shell input keyevent KEYCODE_HOME
sleep 1
adb shell am force-stop "$package"
backup_dir="${1:-$HOME/yibi-backups}"
mkdir -p "$backup_dir"
archive=$(mktemp "$backup_dir/yibi-data-$(date +%Y%m%d-%H%M%S).XXXXXX.tar")
if ! adb exec-out run-as "$package" tar -cf - files shared_prefs > "$archive"; then
    echo "备份失败，请保留旧应用。未完成的文件：$archive" >&2
    exit 1
fi
python3 - "$archive" <<'PYTHON'
import hashlib, json, pathlib, sys, tarfile
path=pathlib.Path(sys.argv[1])
pages=strokes=0
with tarfile.open(path, 'r:') as archive:
    names=[]
    for member in archive:
        p=pathlib.PurePosixPath(member.name)
        if p.is_absolute() or '..' in p.parts or not p.parts or p.parts[0] not in ('files','shared_prefs'):
            raise SystemExit('归档路径不符合预期，请保留旧应用。')
        if not (member.isfile() or member.isdir()):
            raise SystemExit('归档包含非普通文件，请保留旧应用。')
        names.append(member.name)
        if member.isfile() and member.name.startswith('files/ink/') and member.name.endswith('.json'):
            points=json.load(archive.extractfile(member))
            if not isinstance(points,list):
                raise SystemExit('笔迹格式异常，请保留旧应用。')
            pages+=1
            strokes+=len(points)
    if 'shared_prefs/practice.xml' not in names:
        raise SystemExit('未找到设置文件，备份未通过检查，请保留旧应用。')
    print(f'归档读取检查通过：{len(names)} 个项目，{pages} 页笔迹，{strokes} 笔。')
hash_value=hashlib.sha256()
with path.open('rb') as data:
    for block in iter(lambda:data.read(1048576),b''):
        hash_value.update(block)
path.with_suffix('.tar.sha256').write_text(f'{hash_value.hexdigest()}  {path.name}\n')
print(f'备份文件：{path}')
print('这包含笔迹、导入字帖、字体和设置。未执行卸载或修改平板数据。')
PYTHON
