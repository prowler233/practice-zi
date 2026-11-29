$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$dir = 'app/src/main/assets'
Invoke-WebRequest -Uri 'https://raw.githubusercontent.com/lxgw/LxgwWenKai/main/fonts/TTF/LXGWWenKai-Regular.ttf' -OutFile "$dir/practice-font.ttf"
Invoke-WebRequest -Uri 'https://raw.githubusercontent.com/lxgw/LxgwWenKai/main/OFL.txt' -OutFile "$dir/FONT-OFL.txt"
Write-Host 'Font ready. Open the project in Android Studio and build the APK.'
