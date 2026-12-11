$ErrorActionPreference = 'Stop'
if (Test-Path (Join-Path $PSScriptRoot 'local-build.ps1')) { . (Join-Path $PSScriptRoot 'local-build.ps1') }
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK (tested with Android Studio JBR).' }
$sdkRoot = $env:ANDROID_SDK_ROOT
if (!$sdkRoot) { $sdkRoot = $env:ANDROID_HOME }
if (!$sdkRoot) { throw 'Set ANDROID_SDK_ROOT or ANDROID_HOME.' }
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$tools = Join-Path $sdkRoot 'build-tools\36.0.0'
$android = Join-Path $sdkRoot 'platforms\android-37.0\android.jar'
if (!(Test-Path $android)) { $android = Join-Path $sdkRoot 'platforms\android-37\android.jar' }
if (!(Test-Path $android)) { throw 'Android SDK platform 37 is required.' }
if (!$env:POCKET_STORE_PASSWORD) { throw 'Set POCKET_STORE_PASSWORD locally; never commit signing credentials.' }
Set-Location $PSScriptRoot
New-Item -ItemType Directory -Force build,build\classes,build\dex | Out-Null
function Check([string]$stage) { if ($LASTEXITCODE -ne 0) { throw "$stage failed: $LASTEXITCODE" } }
& "$tools\aapt2.exe" compile --dir res -o build\resources.zip
Check 'Compile resources'
if ((Get-FileHash 'libs\zxing-core-3.5.3.jar' -Algorithm SHA256).Hash -ne '8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82') { throw 'ZXing dependency hash mismatch' }
& "$tools\aapt2.exe" link -o build\base.apk -I $android --manifest AndroidManifest.xml -A assets build\resources.zip
Check 'Link resources'
$sources = Get-ChildItem src -Recurse -Filter *.java | ForEach-Object FullName
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -bootclasspath "$android;$tools\core-lambda-stubs.jar" -classpath libs\zxing-core-3.5.3.jar -d build\classes $sources
Check 'Compile Java'
& "$env:JAVA_HOME\bin\jar.exe" cf build\classes.jar -C build\classes .
Check 'Package Java'
& "$tools\d8.bat" --min-api 26 --lib $android --output build\dex build\classes.jar libs\zxing-core-3.5.3.jar
Check 'Convert dex'
Copy-Item build\base.apk build\unsigned.apk -Force
& "$env:JAVA_HOME\bin\jar.exe" uf build\unsigned.apk -C build\dex classes.dex
Check 'Package dex'
& "$tools\zipalign.exe" -f -p 4 build\unsigned.apk build\aligned.apk
Check 'Align APK'
if (!(Test-Path signing.p12)) {
    & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore signing.p12 -storetype PKCS12 -storepass:env POCKET_STORE_PASSWORD -keypass:env POCKET_STORE_PASSWORD -alias pocket -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=DSH Pocket Local Build'
    Check 'Generate local signing key'
}
& "$tools\apksigner.bat" sign --ks signing.p12 --ks-key-alias pocket --ks-pass env:POCKET_STORE_PASSWORD --out DSH-Pocket.apk build\aligned.apk
Check 'Sign APK'
& "$tools\apksigner.bat" verify --verbose DSH-Pocket.apk
Check 'Verify signature'
& "$tools\aapt.exe" dump badging DSH-Pocket.apk
Check 'Inspect manifest'
Get-FileHash DSH-Pocket.apk -Algorithm SHA256
