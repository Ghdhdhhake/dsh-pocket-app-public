param([string]$QrImage)
$ErrorActionPreference = 'Stop'
if (Test-Path (Join-Path $PSScriptRoot 'local-build.ps1')) { . (Join-Path $PSScriptRoot 'local-build.ps1') }
if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME.' }
Push-Location $PSScriptRoot
try {
    New-Item -ItemType Directory -Force build\tests | Out-Null
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -classpath libs\zxing-core-3.5.3.jar -d build\tests src\local\pocket\webapp\ConnectionAddress.java src\local\pocket\webapp\QrDecoder.java tests\QrAndAddressTest.java
    if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed' }
    $testArguments = @('-classpath', 'build\tests;libs\zxing-core-3.5.3.jar', 'QrAndAddressTest')
    if ($QrImage) { $testArguments += $QrImage }
    & "$env:JAVA_HOME\bin\java.exe" @testArguments
    if ($LASTEXITCODE -ne 0) { throw 'Tests failed' }
} finally { Pop-Location }
