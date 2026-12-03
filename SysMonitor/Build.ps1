# Builds SysMonitor.apk without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
# Usage:  powershell -ExecutionPolicy Bypass -File Build.ps1 [-Install]
param([switch]$Install, [string]$Serial)
# 'Continue' because Java tools print progress on stderr; each step is checked via $LASTEXITCODE instead.
$ErrorActionPreference = 'Continue'

$PROJECT_DIR = $PSScriptRoot
$SDK_DIR = "$env:LOCALAPPDATA\Android\Sdk"
$BUILD_TOOLS = "$SDK_DIR\build-tools\34.0.0"
$ANDROID_JAR = "$SDK_DIR\platforms\android-34\android.jar"
$ADB = "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Google.PlatformTools_Microsoft.Winget.Source_8wekyb3d8bbwe\platform-tools\adb.exe"
if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = (Get-ChildItem "C:\Program Files\Microsoft" -Directory -Filter "jdk-17*" | Select-Object -First 1).FullName
}
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

$outDir = Join-Path $PROJECT_DIR "Out"
if (Test-Path $outDir) { Remove-Item -Recurse -Force $outDir }
New-Item -ItemType Directory -Force "$outDir\Gen", "$outDir\Classes", "$outDir\Dex" | Out-Null

function Invoke-Step($name, [scriptblock]$block) {
    Write-Host "==> $name"
    & $block
    if ($LASTEXITCODE -ne 0) { throw "$name failed (exit $LASTEXITCODE)" }
}

Invoke-Step "aapt2 compile" { & "$BUILD_TOOLS\aapt2.exe" compile --dir "$PROJECT_DIR\res" -o "$outDir\res.zip" }
Invoke-Step "aapt2 link" {
    & "$BUILD_TOOLS\aapt2.exe" link "$outDir\res.zip" -I $ANDROID_JAR `
        --manifest "$PROJECT_DIR\AndroidManifest.xml" --java "$outDir\Gen" `
        --min-sdk-version 26 --target-sdk-version 34 -o "$outDir\base.apk"
}

$sources = Get-ChildItem -Recurse "$PROJECT_DIR\src", "$outDir\Gen" -Filter *.java | ForEach-Object FullName
Invoke-Step "javac" { & javac -encoding UTF-8 -source 11 -target 11 -nowarn -Xlint:-options -classpath $ANDROID_JAR -d "$outDir\Classes" $sources }

$classes = Get-ChildItem -Recurse "$outDir\Classes" -Filter *.class | ForEach-Object FullName
Invoke-Step "d8" { & "$BUILD_TOOLS\d8.bat" --release --min-api 26 --lib $ANDROID_JAR --output "$outDir\Dex" $classes }

Write-Host "==> add classes.dex"
Copy-Item "$outDir\base.apk" "$outDir\unsigned.apk"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$outDir\unsigned.apk", 'Update')
[void][System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$outDir\Dex\classes.dex", "classes.dex")
$zip.Dispose()

Invoke-Step "zipalign" { & "$BUILD_TOOLS\zipalign.exe" -p -f 4 "$outDir\unsigned.apk" "$outDir\aligned.apk" }

$keystore = Join-Path $PROJECT_DIR "SysMonitorDebug.keystore"
if (-not (Test-Path $keystore)) {
    Invoke-Step "keytool" {
        & keytool -genkeypair -keystore $keystore -alias sysmonitor -keyalg RSA -keysize 2048 -validity 10000 `
            -storepass android -keypass android -dname "CN=SysMonitor Local, O=Local, C=IN" 2>$null
    }
}
Invoke-Step "apksigner" {
    & "$BUILD_TOOLS\apksigner.bat" sign --ks $keystore --ks-pass pass:android --key-pass pass:android `
        --out "$PROJECT_DIR\SysMonitor.apk" "$outDir\aligned.apk"
}
Write-Host ("Built: {0}  ({1:N0} KB)" -f "$PROJECT_DIR\SysMonitor.apk", ((Get-Item "$PROJECT_DIR\SysMonitor.apk").Length / 1KB))

if ($Install) {
    # -Serial picks one device when several are connected (see "adb devices").
    $target = if ($Serial) { @('-s', $Serial) } else { @() }
    # --user 0: main user only, so a work profile (if any) is never touched.
    Invoke-Step "adb install" { & $ADB @target install -r --user 0 "$PROJECT_DIR\SysMonitor.apk" }
}
